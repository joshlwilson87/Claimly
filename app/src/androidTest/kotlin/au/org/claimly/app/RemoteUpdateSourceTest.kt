package au.org.claimly.app

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RemoteUpdateSourceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val installed = ApkInspector(context).installed()
    private val feed = "https://updates.example/latest.json"
    private val next = installed.version + 1
    private val hash = "0".repeat(64)

    @Test fun checksVersionsAndRejectsCrossOriginDownloads() = runBlocking {
        assertNull(source(metadata(installed.version)).check(feed))
        assertEquals(next, source(metadata(next)).check(feed)?.version)
        val crossOrigin = source(metadata(next).replace("updates.example", "other.example"))
        assertTrue(runCatching { crossOrigin.check(feed) }.isFailure)
    }

    @Test fun rejectsBadChecksumAndIncompleteDownload() = runBlocking {
        val directory = File(context.cacheDir, "claimly-updates")
        val before = directory.list()?.toSet().orEmpty()
        for ((bytes, message) in listOf("wrong" to "checksum mismatch", "cut" to "Incomplete")) {
            val updater = source(metadata(next), bytes)
            val release = checkNotNull(updater.check(feed))
            val progress = mutableListOf<Float>()
            val failure = runCatching { updater.download(release, { progress.add(it) }) }.exceptionOrNull()
            assertTrue(failure?.message, failure?.message?.contains(message) == true)
            assertTrue(progress.all { it in 0f..1f })
            assertEquals(before, directory.list()?.toSet().orEmpty())
        }
    }

    @Test fun rejectsRealSameVersionApkAndUnreadableArchive() {
        val inspector = ApkInspector(context)
        val installedArchive = File(context.applicationInfo.sourceDir)
        assertEquals(installed, inspector.candidate(installedArchive))
        assertTrue(runCatching { inspector.validate(installedArchive) }.exceptionOrNull()
            ?.message?.contains("not newer") == true)
        val invalid = File.createTempFile("broken-", ".apk", context.cacheDir)
        try {
            invalid.writeText("not an archive")
            assertTrue(runCatching { inspector.validate(invalid) }.isFailure)
        } finally {
            invalid.delete()
        }
    }

    private fun metadata(version: Long) =
        """{"schema":1,"versionCode":$version,"bytes":5,"sha256":"$hash","apkUrl":"https://updates.example/update.apk"}"""

    private fun source(metadata: String, download: String = "") = RemoteUpdateSource(context,
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.encodedPath == "/latest.json") metadata else download
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("Test").body(body.toResponseBody()).build()
        }.build())
}
