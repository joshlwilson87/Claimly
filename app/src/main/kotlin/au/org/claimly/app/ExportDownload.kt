package au.org.claimly.app

import au.org.claimly.contracts.*
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Writes only persisted export artifacts, never source receipts. */
internal class ExportDownload(
    private val storage: DocumentAccess,
    private val isRecordedExport: (ExportResult) -> Boolean
) {
    enum class Kind { WORKBOOK, SUPPORTING_PDF, ZIP }

    suspend fun write(result: ExportResult, kind: Kind, index: Int, destination: OutputStream) {
        require(isRecordedExport(result)) { "Only recorded exports can be saved" }
        require(result.workbooks.isNotEmpty() && result.workbooks.size == result.supportingPdfs.size)
        when (kind) {
            Kind.WORKBOOK -> storage.read(result.workbooks[index]).use { it.copyTo(destination) }
            Kind.SUPPORTING_PDF -> storage.read(result.supportingPdfs[index]).use { it.copyTo(destination) }
            Kind.ZIP -> ZipOutputStream(destination).use { zip ->
                result.workbooks.forEachIndexed { i, ref ->
                    zip.putNextEntry(ZipEntry(result.name?.let { ExportNames.workbook(it, i, result.workbooks.size) } ?: "Claim-${i + 1}.xlsx"))
                    storage.read(ref).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                result.supportingPdfs.forEachIndexed { i, ref ->
                    zip.putNextEntry(ZipEntry(result.name?.let { ExportNames.pdf(it, i, result.supportingPdfs.size) } ?: "Supporting-${i + 1}.pdf"))
                    storage.read(ref).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }
}
