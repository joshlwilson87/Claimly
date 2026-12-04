package au.org.claimly.ui

import android.net.Uri
import android.content.Intent
import au.org.claimly.contracts.DocumentRef
import au.org.claimly.contracts.ExportResult

/** Optional host bridge. Lead owns FileProvider, URI grants and export resolution. */
enum class ExportFileKind { WORKBOOK, SUPPORTING_PDF, ZIP }

interface ClaimlyPlatform {
    val receiptAi: ReceiptAi? get() = null
    fun longReceiptIntent(): Intent? = null
    fun longReceiptResult(data: Intent?): DocumentRef? = null
    /** Return a writable content URI for a new private JPEG capture. */
    suspend fun createCapture(): Uri
    /** Idempotently remove temporary capture and revoke any grants. */
    suspend fun releaseCapture(uri: Uri)
    /** Resolve opaque export refs and launch the system share chooser. */
    suspend fun shareExport(result: ExportResult)
    suspend fun saveExport(result: ExportResult, kind: ExportFileKind, index: Int, destination: Uri)
}
