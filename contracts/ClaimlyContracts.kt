package au.org.claimly.contracts

enum class ClaimKind { PERSONAL, EMPLOYMENT, VEHICLE, REIMBURSEMENT }
enum class BatchKind { MDBA, REIMBURSEMENT }
enum class BatchState { DRAFT, EXPORTED, SUBMITTED, PAID }
data class DocumentRef(val id: String)
data class PageRect(val page: Int, val left: Double, val top: Double, val right: Double, val bottom: Double) {
    init { require(page >= 0 && left >= 0 && top >= 0 && right <= 1 && bottom <= 1 && left < right && top < bottom) }
}
data class Candidate<T>(val value: T, val regions: List<PageRect> = emptyList())
data class ItemCandidate(val id: String, val description: String, val grossCents: Long, val gstCents: Long?, val regions: List<PageRect>, val adjustment: Boolean = false, val quantity: String? = null, val unitPrice: String? = null, val suggestedKind: ClaimKind? = null, val amountUncertain: Boolean = false, val suggestedAccount: String? = null)
data class ReceiptDetails(val abn: String? = null, val number: String? = null, val subtotalCents: Long? = null, val paymentMethod: String? = null)
data class Extraction(val totals: List<Candidate<Long>>, val taxes: List<Candidate<Long>>, val dates: List<Candidate<String>>, val merchants: List<Candidate<String>>, val items: List<ItemCandidate>, val warnings: List<String>, val details: ReceiptDetails = ReceiptDetails())
data class Invoice(val id: String, val document: DocumentRef, val merchant: String, val date: String, val grossCents: Long, val gstCents: Long?, val details: ReceiptDetails = ReceiptDetails())
data class ReviewedReceiptItem(
    val id: String, val description: String, val grossCents: Long, val gstCents: Long?,
    val quantity: String? = null, val unitPrice: String? = null, val adjustment: Boolean = false
)
data class AllocatableReceiptItem(val item: ReviewedReceiptItem, val remainingGross: Long, val remainingGst: Long?)
data class Allocation(val itemId: String, val grossCents: Long, val gstCents: Long?)
data class Expense(val id: String, val invoiceId: String, val kind: ClaimKind, val date: String, val description: String, val grossCents: Long, val gstCents: Long?, val account: String?, val businessPercent: String?, val allocations: List<Allocation> = emptyList(), val masks: List<PageRect> = emptyList())
data class Batch(val id: String, val kind: BatchKind, val state: BatchState, val expenses: List<Expense>, val name: String? = null)
data class SupportingEntry(val document: DocumentRef, val reference: String, val description: String, val grossCents: Long, val claimGstCents: Long, val masks: List<PageRect>)
data class ExportResult(val workbooks: List<DocumentRef>, val supportingPdfs: List<DocumentRef>, val name: String? = null)
/** One naming rule for downloads, ZIP entries and shared attachments. */
object ExportNames {
    fun stem(name: String): String = name.trim().replace(Regex("[^\\p{L}\\p{N} _-]+"), "-")
        .trim(' ', '-', '_').take(100).trimEnd().ifBlank { "Claim" }
    fun workbook(name: String, index: Int, count: Int): String =
        stem(name) + (if (count > 1) " - Part ${index + 1}" else "") + ".xlsx"
    fun pdf(name: String, index: Int, count: Int): String =
        stem(name) + " - Receipts" + (if (count > 1) " - Part ${index + 1}" else "") + ".pdf"
}
interface DocumentAccess { suspend fun read(ref: DocumentRef): java.io.InputStream; suspend fun store(mimeType: String, input: java.io.InputStream): DocumentRef }
interface DocumentEngine { suspend fun extract(document: DocumentRef): Extraction; suspend fun preview(document: DocumentRef, page: Int, masks: List<PageRect>): ByteArray; suspend fun compileSupportingPdf(entries: List<SupportingEntry>): DocumentRef }
interface ClaimActions {
    suspend fun importDocument(mimeType: String, input: java.io.InputStream): DocumentRef
    suspend fun extract(document: DocumentRef): Extraction
    suspend fun saveInvoice(invoice: Invoice)
    suspend fun saveReviewedInvoice(invoice: Invoice, items: List<ReviewedReceiptItem>) {
        require(items.isEmpty())
        saveInvoice(invoice)
    }
    suspend fun receiptItems(invoiceId: String): List<AllocatableReceiptItem> = emptyList()
    suspend fun invoices(): List<Invoice>
    suspend fun batches(): List<Batch>
    suspend fun createBatch(kind: BatchKind): Batch
    suspend fun renameBatch(batchId: String, name: String) { throw UnsupportedOperationException("Renaming unavailable") }
    suspend fun deleteDraft(batchId: String) { throw UnsupportedOperationException("Deletion unavailable") }
    suspend fun saveExpense(batchId: String, expense: Expense)
    suspend fun removeExpense(batchId: String, expenseId: String)
    suspend fun preview(document: DocumentRef, page: Int, masks: List<PageRect>): ByteArray
    suspend fun recordedExport(batchId: String): ExportResult? = null
    suspend fun renameExport(batchId: String, name: String): ExportResult = throw UnsupportedOperationException("Renaming is unavailable")
    suspend fun exportNamed(batchId: String, name: String): ExportResult = export(batchId)
    suspend fun export(batchId: String): ExportResult
    suspend fun transition(batchId: String, target: BatchState)
    suspend fun accounts(): List<String>
    suspend fun addAccount(name: String)
}
