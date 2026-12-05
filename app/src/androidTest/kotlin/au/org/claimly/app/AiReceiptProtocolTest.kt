package au.org.claimly.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.*
import au.org.claimly.documents.SectionPdf
import au.org.claimly.ui.readingDifferences
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AiReceiptProtocolTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun originalPhotoIsSentAndNewItemsCanReplaceWrongOfflineValues() = runBlocking {
        fixture(jpeg("Coffee 4.00")) { provider, requests, _ ->
            provider.setKey("sk-synthetic-key-for-test-only")
            assertTrue(provider.configured())
            val document = DocumentRef("photo")
            val reading = provider.read(document) {}
            assertEquals(700L, reading.totals.single().value)
            assertEquals(listOf("Coffee", "Milk"), reading.items.map { it.description })
            assertEquals(0L, reading.items.last().gstCents)
            assertEquals("General", reading.items.first().suggestedAccount)
            val wrong = reading.copy(totals = listOf(Candidate(400L)), items = reading.items.take(1))
            assertTrue(readingDifferences(wrong, reading).any { "totals differ" in it })
            assertTrue(readingDifferences(wrong, reading).any { "line items" in it })
            assertEquals(reading, provider.read(document) {})
            assertEquals(1, requests.size)
            val request = requests.single()
            assertEquals("gpt-5.4-mini", request.getString("model"))
            assertFalse(request.getBoolean("store"))
            val parts = userParts(request)
            assertEquals(1, parts.count { it.getString("type") == "image_url" })
            val image = parts.single { it.getString("type") == "image_url" }.getJSONObject("image_url")
            assertTrue(image.getString("url").startsWith("data:image/jpeg;base64,/9j/"))
            assertEquals("high", image.getString("detail"))
            assertFalse(request.toString().contains("sk-synthetic-key"))
            assertEquals(2300L, provider.usage().inputTokens)
            assertEquals(600L, provider.usage().outputTokens)
        }
    }

    @Test fun longReceiptUsesOrderedOriginalsAndContextOnlyOverlap() = runBlocking {
        val pdf = ByteArrayOutputStream().also { output ->
            val pages = SectionPdf(output)
            (1..5).forEach { pages.page(jpeg("Synthetic section $it"), 400, 600, 1) }
            pages.finish()
        }.toByteArray()
        fixture(pdf) { provider, requests, _ ->
            provider.setKey("sk-synthetic-key-for-test-only")
            val reading = provider.read(DocumentRef("long")) {}
            assertEquals(2, requests.size)
            val first = userParts(requests[0])
            val second = userParts(requests[1])
            assertEquals(3, first.count { it.getString("type") == "image_url" })
            assertEquals(3, second.count { it.getString("type") == "image_url" })
            assertTrue(second.first().getString("text").startsWith("Section 3: preceding context only"))
            assertEquals(first.last().toString(), second[1].toString())
            // Both batches really printed a coffee. Do not globally deduplicate equal lines.
            assertEquals(2, reading.items.count { it.description == "Coffee" })
            assertTrue(reading.warnings.any { "do not match" in it })
            assertTrue(reading.warnings.any { "context-only" in it })
        }
    }

    @Test fun multipageImportedPdfUsesRenderedPageImages() = runBlocking {
        val pdf = instrumentation.context.assets.open("two-pages.pdf").use { it.readBytes() }
        fixture(pdf) { provider, requests, _ ->
            provider.setKey("sk-synthetic-key-for-test-only")
            assertEquals(700L, provider.read(DocumentRef("pdf")) {}.totals.single().value)
            assertEquals(2, userParts(requests.single()).count { it.getString("type") == "image_url" })
        }
    }

    @Test fun missingKeyMalformedResponseQuotaAndNetworkErrorsAreSafe() = runBlocking {
        fixture(jpeg("Receipt")) { provider, requests, mode ->
            suspend fun failure(): String = runCatching { provider.read(DocumentRef("retry")) {} }
                .exceptionOrNull()?.message.orEmpty()
            assertFalse(provider.configured())
            assertTrue(failure().contains("Configure"))
            assertTrue(requests.isEmpty())
            provider.setKey("sk-synthetic-key-for-test-only")
            mode.value = "bad-key"
            assertTrue(failure().contains("rejected"))
            mode.value = "quota"
            assertTrue(failure().contains("insufficient"))
            mode.value = "malformed"
            assertTrue(failure().contains("could not complete any receipt sections"))
            mode.value = "network"
            assertTrue(failure().contains("connect"))
            assertEquals(4, requests.size)
            mode.value = "ok"
            assertEquals(700L, provider.read(DocumentRef("retry")) {}.totals.single().value)
            assertEquals(5, requests.size)
        }
    }

    @Test fun cancellationCancelsCallAndRetryWorks() = runBlocking {
        fixture(jpeg("Receipt")) { provider, requests, mode ->
            provider.setKey("sk-synthetic-key-for-test-only")
            mode.value = "wait"
            val job = launch { provider.read(DocumentRef("cancel")) {} }
            assertTrue(withContext(Dispatchers.IO) { mode.entered.await(20, TimeUnit.SECONDS) })
            job.cancelAndJoin()
            assertTrue(withContext(Dispatchers.IO) { mode.cancelled.await(10, TimeUnit.SECONDS) })
            mode.value = "ok"
            assertEquals(700L, provider.read(DocumentRef("cancel")) {}.totals.single().value)
            assertEquals(2, requests.size)
        }
    }

    @Test fun unreadableAmountsAreBlankAndFinancialInconsistenciesAreFlagged() {
        val json = JSONObject(receipt)
        json.getJSONArray("items").getJSONObject(1).put("gross_cents", JSONObject.NULL)
        val batch = ReceiptImageBatch(null, listOf(ReceiptImage(1, "data:image/jpeg;base64,test")))
        val reading = AiReceiptProtocol.combine(listOf(AiReceiptProtocol.parse(JSONObject(response(json.toString())), 0, batch)))
        assertTrue(reading.items.last().amountUncertain)
        assertTrue(reading.warnings.any { "unreadable" in it })
        val bogus = json.getJSONArray("items").getJSONObject(0)
        bogus.put("gross_cents", "400")
        val recovered = AiReceiptProtocol.parse(JSONObject(response(json.toString())), 0, batch)
        assertEquals(700L, recovered.totals.single().value)
        assertTrue(recovered.items.first().amountUncertain)
        assertTrue(recovered.warnings.any { "invalid gross cents" in it })
    }

    @Test fun unexpectedOptionalFieldsDoNotDiscardValidReading() {
        val json = JSONObject(receipt)
        json.put("payment_method", "unknown")
        val item = json.getJSONArray("items").getJSONObject(0)
        item.put("quantity", "1 x").put("category", "OTHER").put("account", "Unknown")
        val batch = ReceiptImageBatch(null, listOf(ReceiptImage(1, "data:image/jpeg;base64,test")))
        val reading = AiReceiptProtocol.parse(JSONObject(response(json.toString())), 0, batch)
        assertEquals(700L, reading.totals.single().value)
        assertEquals(400L, reading.items.first().grossCents)
        assertEquals(2, reading.items.size)
        assertTrue(reading.warnings.isNotEmpty())
    }

    @Test fun truncatedBatchRetriesIndividualSections() = runBlocking {
        val pdf = ByteArrayOutputStream().also { output ->
            val pages = SectionPdf(output)
            (1..3).forEach { pages.page(jpeg("Synthetic section $it"), 400, 600, 1) }
            pages.finish()
        }.toByteArray()
        fixture(pdf) { provider, requests, mode ->
            provider.setKey("sk-synthetic-key-for-test-only")
            mode.value = "split"
            val reading = provider.read(DocumentRef("split")) {}
            assertEquals(4, requests.size)
            assertEquals(700L, reading.totals.single().value)
            assertEquals(6, reading.items.size)
        }
    }

    @Test fun partialReadingPreservesItemsButNeverPrefillsTotalsOrCachesFailure() = runBlocking {
        val pdf = ByteArrayOutputStream().also { output ->
            val pages = SectionPdf(output)
            (1..3).forEach { pages.page(jpeg("Synthetic section $it"), 400, 600, 1) }
            pages.finish()
        }.toByteArray()
        fixture(pdf) { provider, requests, mode ->
            provider.setKey("sk-synthetic-key-for-test-only")
            val document = DocumentRef("partial")
            mode.value = "partial"
            val reading = provider.read(document) {}
            assertEquals(4, requests.size)
            assertEquals(4, reading.items.size)
            assertTrue(reading.totals.isEmpty())
            assertTrue(reading.taxes.isEmpty())
            assertTrue(reading.warnings.first().contains("sections 3 were not read"))
            mode.value = "ok"
            val retry = provider.read(document) {}
            assertEquals(5, requests.size)
            assertEquals(700L, retry.totals.single().value)
        }
    }

    private class Mode {
        @Volatile var value = "ok"
        val entered = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
    }

    private suspend fun fixture(bytes: ByteArray, test: suspend (OpenAiReceiptReview, List<JSONObject>, Mode) -> Unit) {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "vision-test-").toFile()
        val prefs = "vision-test-${UUID.randomUUID()}"
        val requests = java.util.Collections.synchronizedList(mutableListOf<JSONObject>())
        val mode = Mode()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            requireNotNull(request.body).writeTo(buffer)
            val posted = JSONObject(buffer.readUtf8())
            requests.add(posted)
            val labels = userParts(posted).filter { it.getString("type") == "text" }.map { it.getString("text") }
            val firstNew = labels.first { it.contains("new receipt evidence") }.substringAfter("Section ").substringBefore(':').toInt()
            val answer = JSONObject(receipt)
            val items = answer.getJSONArray("items")
            for (index in 0 until items.length()) items.getJSONObject(index).put("section", firstNew)
            labels.firstOrNull { it.contains("preceding context only") }?.let { label ->
                val contextNumber = label.substringAfter("Section ").substringBefore(':').toInt()
                items.put(JSONObject(items.getJSONObject(0).toString()).put("section", contextNumber))
            }
            val (code, body) = when (mode.value) {
                "bad-key" -> 401 to "{}"
                "quota" -> 429 to """{"error":{"code":"insufficient_quota"}}"""
                "malformed" -> 200 to """{"choices":[{"finish_reason":"length"}]}"""
                "split" -> if (labels.count { it.contains("new receipt evidence") } > 1)
                    200 to """{"choices":[{"finish_reason":"length"}]}""" else 200 to response(answer.toString())
                "partial" -> if (labels.count { it.contains("new receipt evidence") } > 1 || firstNew == 3)
                    200 to """{"choices":[{"finish_reason":"length"}]}""" else 200 to response(answer.toString())
                "network" -> throw java.io.IOException("Synthetic network failure")
                "wait" -> {
                    mode.entered.countDown()
                    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                    while (!chain.call().isCanceled() && System.nanoTime() < end) Thread.sleep(20)
                    if (chain.call().isCanceled()) mode.cancelled.countDown()
                    throw java.io.IOException("Synthetic cancelled request")
                }
                else -> 200 to response(answer.toString())
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("synthetic")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val storage = object : DocumentAccess {
            override suspend fun read(ref: DocumentRef) = ByteArrayInputStream(bytes)
            override suspend fun store(mimeType: String, input: java.io.InputStream): DocumentRef = error("Unexpected write")
        }
        try {
            test(OpenAiReceiptReview(context, storage, client, File(directory, "key.enc"), prefs), requests, mode)
        } finally {
            client.dispatcher.cancelAll()
            context.deleteSharedPreferences(prefs)
            directory.deleteRecursively()
        }
    }

    private fun userParts(request: JSONObject): List<JSONObject> {
        val array = request.getJSONArray("messages").getJSONObject(1).getJSONArray("content")
        return (0 until array.length()).map(array::getJSONObject)
    }

    private fun jpeg(label: String): ByteArray {
        val bitmap = Bitmap.createBitmap(400, 600, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.drawText(label, 18f, 120f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 28f })
            ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }.toByteArray()
        } finally { bitmap.recycle() }
    }

    private fun response(content: String) = JSONObject()
        .put("choices", org.json.JSONArray().put(JSONObject().put("finish_reason", "stop")
            .put("message", JSONObject().put("content", content))))
        .put("usage", JSONObject().put("prompt_tokens", 2300).put("completion_tokens", 600)).toString()

    private companion object {
        val receipt = """
            {"merchant":"Synthetic Café","abn":"51824753556","date":"2026-12-04","number":"R-17",
            "subtotal_cents":700,"gst_cents":36,"total_cents":700,"payment_method":"eftpos",
            "items":[
              {"description":"Coffee","gross_cents":400,"gst_cents":36,"quantity":"1","unit_price":"4.00","adjustment":false,"category":"REIMBURSEMENT","account":"General","section":1},
              {"description":"Milk","gross_cents":300,"gst_cents":0,"quantity":null,"unit_price":null,"adjustment":false,"category":null,"account":null,"section":1}
            ],"warnings":[]}
        """.trimIndent()
    }
}
