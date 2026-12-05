package au.org.claimly.app

import android.content.Context
import au.org.claimly.contracts.DocumentAccess
import au.org.claimly.contracts.DocumentRef
import au.org.claimly.contracts.Extraction
import au.org.claimly.data.AndroidKeys
import au.org.claimly.data.EncryptedEnvelope
import au.org.claimly.ui.ReceiptAi
import au.org.claimly.ui.ReceiptAiUsage
import au.org.claimly.ui.ReceiptReadPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class OpenAiReceiptReview(
    context: Context,
    storage: DocumentAccess,
    private val calls: Call.Factory = client,
    private val file: File = File(context.noBackupFilesDir, "receipt-ai-key.enc"),
    preferenceFile: String = "claimly-multimodal-reader-v1"
) : ReceiptAi {
    private val images = ReceiptVisionImages(storage, context.cacheDir)
    private val preferences = context.getSharedPreferences(preferenceFile, Context.MODE_PRIVATE)
    private var cached: Pair<DocumentRef, Extraction>? = null
    private fun envelope(create: Boolean) = EncryptedEnvelope(AndroidKeys.load("claimly-receipt-ai-v1", create), 4096)

    override suspend fun configured(): Boolean = withContext(Dispatchers.IO) { file.isFile }

    override suspend fun setKey(key: String?) = withContext(Dispatchers.IO) {
        cached = null
        if (key == null) {
            check(!file.exists() || file.delete())
            preferences.edit().remove("preference").apply()
        } else {
            require(key.matches(Regex("sk-[A-Za-z0-9_-]{12,490}")))
            val bytes = key.encodeToByteArray()
            try { envelope(true).write(file, bytes, "openai-receipt-api-key-v1") } finally { bytes.fill(0) }
        }
    }

    override fun preference(): ReceiptReadPreference = preferences.getString("preference", null)?.let {
        runCatching { ReceiptReadPreference.valueOf(it) }.getOrNull()
    } ?: ReceiptReadPreference.ASK

    override suspend fun setPreference(value: ReceiptReadPreference) = withContext(Dispatchers.IO) {
        check(preferences.edit().putString("preference", value.name).commit())
    }

    override fun usage() = ReceiptAiUsage(preferences.getLong("requests", 0), preferences.getLong("input", 0),
        preferences.getLong("output", 0))

    @Synchronized private fun record(requests: Long, input: Long = 0, output: Long = 0) {
        val prior = usage()
        preferences.edit().putLong("requests", prior.requests + requests)
            .putLong("input", prior.inputTokens + input).putLong("output", prior.outputTokens + output).apply()
    }

    override suspend fun read(document: DocumentRef, onProgress: (Int) -> Unit): Extraction = withContext(Dispatchers.IO) {
        if (!file.isFile) throw IOException("Configure your OpenAI API key in Settings first.")
        cached?.takeIf { it.first == document }?.let { return@withContext it.second }
        val bytes = envelope(false).read(file, "openai-receipt-api-key-v1")
        val key = try { bytes.decodeToString() } finally { bytes.fill(0) }
        val results = mutableListOf<Extraction>()
        val missing = mutableListOf<Int>()
        suspend fun readBatch(batch: ReceiptImageBatch) {
            onProgress(batch.images.last().ordinal)
            try {
                results.add(sendBatch(key, batch, results.size))
            } catch (failure: ReceiptResponseException) {
                if (!failure.canSplit) throw failure
                if (batch.images.size <= 1) {
                    missing.addAll(batch.images.map { it.ordinal })
                    return
                }
                // At most one subdivision per original batch; never retry auth or quota failures.
                var preceding = batch.context
                for (image in batch.images) {
                    try {
                        results.add(sendBatch(key, ReceiptImageBatch(preceding, listOf(image)), results.size))
                    } catch (sectionFailure: ReceiptResponseException) {
                        if (!sectionFailure.canSplit) throw sectionFailure
                        missing.add(image.ordinal)
                    }
                    preceding = image
                }
            }
        }
        images.read(document) { batch -> readBatch(batch) }
        if (results.isEmpty()) throw ReceiptResponseException("AI could not complete any receipt sections. Retry or read offline.")
        val combined = AiReceiptProtocol.combine(results)
        if (missing.isNotEmpty()) {
            // Never prefill transaction totals from an incomplete receipt. Do not cache partial readings.
            combined.copy(
                totals = emptyList(), taxes = emptyList(),
                warnings = listOf("Incomplete AI reading: sections " + missing.joinToString(", ") +
                    " were not read. Check the original receipt, enter the final total and GST manually, and review missing items.") + combined.warnings
            )
        } else combined.also { cached = document to it }
    }

    internal suspend fun sendBatch(key: String, batch: ReceiptImageBatch, number: Int): Extraction {
        val request = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(AiReceiptProtocol.request(batch).toString().toRequestBody("application/json".toMediaType()))
            .build()
        record(1)
        val status = send(request)
        if (status.code !in 200..299) {
            val code = runCatching { JSONObject(status.body).optJSONObject("error")?.optString("code") }.getOrNull()
            throw IOException(when {
                status.code == 401 || status.code == 403 -> "OpenAI rejected the API key or its model permissions. Check Settings."
                code == "insufficient_quota" || status.code == 402 -> "The OpenAI project has insufficient API credit or quota."
                status.code == 429 -> "OpenAI is rate limited. Retry when ready or use offline reading."
                else -> "OpenAI could not read the receipt (HTTP ${status.code}). Retry or use offline reading."
            })
        }
        return try {
            val json = JSONObject(status.body)
            val usage = AiReceiptProtocol.usage(json)
            record(0, usage.inputTokens, usage.outputTokens)
            AiReceiptProtocol.parse(json, number, batch)
        } catch (failure: ReceiptResponseException) {
            throw failure
        } catch (_: Exception) {
            throw ReceiptResponseException("OpenAI returned an invalid structured receipt response.", true)
        }
    }

    private data class Status(val code: Int, val body: String)
    private suspend fun send(request: Request): Status = suspendCancellableCoroutine { continuation ->
        val call = calls.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(IOException("AI receipt review could not connect."))
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        val body = it.body?.byteStream()?.readBytesBounded(if (it.isSuccessful) 256 * 1024 else 8192)
                            ?.decodeToString().orEmpty()
                        if (continuation.isActive) continuation.resume(Status(it.code, body))
                    } catch (_: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(IOException("AI receipt review returned an unreadable response."))
                    }
                }
            }
        })
    }

    private fun java.io.InputStream.readBytesBounded(max: Int): ByteArray {
        val result = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            require(read in 1..(max - result.size()))
            result.write(buffer, 0, read)
        }
        return result.toByteArray()
    }

    companion object {
        private val client = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(10, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
