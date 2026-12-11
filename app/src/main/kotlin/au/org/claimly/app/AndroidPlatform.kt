package au.org.claimly.app

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import au.org.claimly.contracts.*
import au.org.claimly.ui.ClaimlyPlatform
import au.org.claimly.ui.ExportFileKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Only persisted export results may be shared. No original document paths are exposed. */
class AndroidPlatform(private val activity: Activity, private val storage: DocumentAccess,
                      private val isRecordedExport: (ExportResult) -> Boolean): ClaimlyPlatform {
    override val receiptAi: au.org.claimly.ui.ReceiptAi = OpenAiReceiptReview(activity.applicationContext, storage)
    override fun longReceiptIntent() = Intent(activity, LongReceiptActivity::class.java)
    override fun longReceiptResult(data: Intent?): DocumentRef? =
        data?.getStringExtra(LongReceiptActivity.DOCUMENT_ID)?.let(::DocumentRef)

    private val authority = activity.packageName + ".files"
    private val captures = File(activity.cacheDir, "claimly-capture")
    private val shares = File(activity.cacheDir, "claimly-share")
    private fun uri(file: File) = FileProvider.getUriForFile(activity, authority, file)
    override suspend fun createCapture(): Uri = withContext(Dispatchers.IO) {
        check(captures.isDirectory || captures.mkdirs())
        uri(File.createTempFile("capture-", ".jpg", captures))
    }
    override suspend fun releaseCapture(uri: Uri) = withContext(Dispatchers.IO) {
        require(uri.authority == authority && uri.pathSegments.size == 2 && uri.pathSegments.first() == "capture")
        val name = uri.pathSegments.last(); require(name.matches(Regex("capture-[A-Za-z0-9-]+\\.jpg")))
        activity.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        File(captures, name).delete(); Unit
    }
    override suspend fun shareExport(result: ExportResult) {
        val folder = File(shares, UUID.randomUUID().toString())
        try {
            val uris = withContext(Dispatchers.IO) {
                require(isRecordedExport(result)) { "Only recorded claim exports can be shared" }
                require(result.workbooks.isNotEmpty() && result.workbooks.size == result.supportingPdfs.size)
                check(folder.mkdirs())
                val files = result.workbooks.mapIndexed { i, ref -> ref to (result.name?.let { ExportNames.workbook(it, i, result.workbooks.size) } ?: "Claim-${i+1}.xlsx") } +
                    result.supportingPdfs.mapIndexed { i, ref -> ref to (result.name?.let { ExportNames.pdf(it, i, result.supportingPdfs.size) } ?: "Supporting-${i+1}.pdf") }
                ArrayList(files.map { (ref, name) ->
                    val file = File(folder, name)
                    storage.read(ref).use { input -> file.outputStream().use { input.copyTo(it) } }
                    uri(file)
                })
            }
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = ClipData.newRawUri("Claim export", uris.first()).apply {
                        uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                }
                activity.startActivity(Intent.createChooser(intent, "Share claim export"))
            }
        } catch (e: Throwable) { folder.deleteRecursively(); throw e }
    }
    /** Destination must come from the user's CreateDocument picker. */
    override suspend fun saveExport(result: ExportResult, kind: ExportFileKind,
                                    index: Int, destination: Uri) = withContext(Dispatchers.IO) {
        require(destination.scheme == "content")
        require(isRecordedExport(result))
        require(result.workbooks.isNotEmpty() && result.workbooks.size == result.supportingPdfs.size)
        if (kind != ExportFileKind.ZIP) require(index in result.workbooks.indices)
        val output = checkNotNull(activity.contentResolver.openOutputStream(destination, "wt")) {
            "Could not open the selected destination"
        }
        output.use { ExportDownload(storage, isRecordedExport).write(result, ExportDownload.Kind.valueOf(kind.name), index, it) }
    }

    /** Invoke at cold start; never delete an active camera capture. */
    suspend fun pruneExpired(now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        listOf(captures, shares).forEach { root -> root.listFiles()?.forEach { file ->
            if (now - file.lastModified() > 24 * 60 * 60 * 1000L) file.deleteRecursively()
        } }; Unit
    }
}
