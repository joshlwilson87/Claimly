package au.org.claimly.app

import android.content.Context
import au.org.claimly.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** A release feed supplies metadata, not trust: every APK must also match the installed signer. */
internal class RemoteUpdateSource(
    private val context: Context,
    private val client: OkHttpClient = defaultClient
) {
    val feed: String = BuildConfig.CLAIMLY_UPDATE_FEED

    data class Release(val version: Long, val url: HttpUrl, val sha256: String, val bytes: Long)
    private fun https(value: String): HttpUrl = value.toHttpUrl().also {
        require(it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null) {
            "An HTTPS update URL without embedded credentials is required."
        }
    }

    // GitHub release downloads redirect to short-lived signed CDN URLs.
    // Follow only HTTPS redirects from this repository's release path to GitHub's asset CDN.
    private fun request(url: HttpUrl, accept: String? = null): okhttp3.Response {
        val github = url.host == "github.com" &&
            url.encodedPath.startsWith("/joshlwilson87/Claimly/releases/download/", ignoreCase = true)
        var current = url
        repeat(5) {
            val builder = Request.Builder().url(current)
            accept?.let { builder.header("Accept", it) }
            val response = client.newCall(builder.build()).execute()
            if (response.code !in setOf(301, 302, 303, 307, 308)) return response
            val next = response.header("Location")?.let { current.resolve(it) }
            response.close()
            require(github && next != null && next.isHttps && next.port == 443 &&
                next.username.isEmpty() && next.password.isEmpty() && next.fragment == null &&
                (next.host == "release-assets.githubusercontent.com" ||
                    next.host == "objects.githubusercontent.com" ||
                    (next.host == "github.com" && next.encodedPath.startsWith("/joshlwilson87/Claimly/releases/download/", ignoreCase = true)))) {
                "Unexpected update redirect."
            }
            current = next
        }
        error("Too many update redirects.")
    }

    suspend fun check(feed: String): Release? = withContext(Dispatchers.IO) {
        val url = https(feed)
        request(url, "application/json").use { response ->
            require(response.isSuccessful) { "Update check failed (HTTP ${response.code})." }
            val body = checkNotNull(response.body)
            val source = body.source()
            require(!source.request(16385)) { "Update metadata is too large." }
            val json = JSONObject(source.readUtf8())
            require(json.getInt("schema") == 1) { "Unsupported update feed." }
            val version = json.getLong("versionCode")
            require(version in 1..2_100_000_000L)
            val apk = https(json.getString("apkUrl"))
            require(apk.host == url.host && apk.port == url.port) { "Update file must use the feed server." }
            val hash = json.getString("sha256").lowercase()
            require(hash.matches(Regex("[0-9a-f]{64}"))) { "Invalid APK checksum." }
            val size = json.getLong("bytes")
            require(size in 1..ApkInspector.MAX_APK_BYTES) { "Invalid APK size." }
            if (version <= ApkInspector(context).installed().version) null
            else Release(version, apk, hash, size)
        }
    }

    suspend fun download(release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        require(release.url.isHttps && release.bytes in 1..ApkInspector.MAX_APK_BYTES)
        val directory = File(context.cacheDir, "claimly-updates")
        check(directory.isDirectory || directory.mkdirs())
        val file = File.createTempFile("update-", ".apk", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            request(release.url).use { response ->
                require(response.isSuccessful) { "Update download failed (HTTP ${response.code})." }
                checkNotNull(response.body).byteStream().use { input ->
                    var percent = 0
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            require(count <= release.bytes) { "APK exceeds advertised size." }
                            digest.update(buffer, 0, n)
                            output.write(buffer, 0, n)
                            val completed = (count * 100 / release.bytes).toInt()
                            if (completed != percent) {
                                percent = completed
                                onProgress(percent / 100f)
                            }
                        }
                    }
                }
            }
            require(count == release.bytes) { "Incomplete APK download." }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            require(hash == release.sha256) { "APK checksum mismatch." }
            require(ApkInspector(context).validate(file).version == release.version) { "APK version differs from update feed." }
            file
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }
    private companion object {
        private val defaultClient = OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS).build()
    }
}
