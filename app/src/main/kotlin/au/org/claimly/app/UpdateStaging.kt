package au.org.claimly.app

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

internal class UpdateStaging(private val context: Context) {
    private val directory = File(context.cacheDir, "claimly-updates")

    suspend fun stage(uri: Uri): File = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Choose an APK using the system file picker." }
        check(directory.isDirectory || directory.mkdirs())
        val file = File.createTempFile("update-", ".apk", directory)
        try {
            val input = requireNotNull(context.contentResolver.openInputStream(uri)) {
                "Could not open the selected APK."
            }
            input.use { source ->
                file.outputStream().use { destination ->
                    val buffer = ByteArray(64 * 1024)
                    var count = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        count += read
                        require(count <= ApkInspector.MAX_APK_BYTES) { "APK exceeds the size limit." }
                        destination.write(buffer, 0, read)
                    }
                }
            }
            ApkInspector(context).validate(file)
            file
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    suspend fun discard(file: File) = withContext(Dispatchers.IO) {
        require(file.canonicalFile.parentFile == directory.canonicalFile)
        file.delete()
    }
}
