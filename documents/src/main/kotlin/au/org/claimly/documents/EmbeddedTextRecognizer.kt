package au.org.claimly.documents

import java.io.File

/** Optional local PDF backend. Coordinates must match PdfRenderer's displayed page.
 * Return null for unsupported pages. Implementations must not retain the temporary file.
 * Embedded text is advisory: invisible or stale text layers may differ from rendered pixels.
 */
interface EmbeddedTextRecognizer {
    suspend fun recognize(file: File, page: Int): List<ReceiptLine>?
}
