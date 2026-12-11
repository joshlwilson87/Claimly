package au.org.claimly.core

import au.org.claimly.contracts.*
import au.org.claimly.data.Ledger
import au.org.claimly.data.InvoiceItem
import au.org.claimly.export.*
import java.io.InputStream

/** Caller must dispatch blocking operations off the Android main thread. */
interface ExportConfiguration {
    suspend fun template(kind: BatchKind): InputStream
    suspend fun headers(batch: Batch): Map<String, CellValue>
}
class ClaimService(private val ledger: Ledger, private val storage: DocumentAccess,
                   private val documents: DocumentEngine, private val config: ExportConfiguration): ClaimActions {
    override suspend fun importDocument(mimeType: String, input: InputStream): DocumentRef = input.use {
        require(mimeType in setOf("application/pdf", "image/jpeg", "image/png"))
        storage.store(mimeType, it)
    }
    override suspend fun extract(document: DocumentRef) = documents.extract(document)
    override suspend fun saveInvoice(invoice: Invoice) = ledger.saveInvoice(invoice)
    override suspend fun saveReviewedInvoice(invoice: Invoice, items: List<ReviewedReceiptItem>) =
        ledger.saveReviewedInvoice(invoice, items.map {
            InvoiceItem(invoice.id, it.id, it.grossCents, it.gstCents, it.description, it.quantity, it.unitPrice, it.adjustment)
        })
    override suspend fun receiptItems(invoiceId: String): List<AllocatableReceiptItem> {
        val snapshot = ledger.snapshot()
        val allocated = snapshot.batches.values.flatMap { it.expenses }.filter { it.invoiceId == invoiceId }
            .flatMap { it.allocations }.groupBy { it.itemId }
        return snapshot.items.filter { it.invoiceId == invoiceId && !it.adjustment }.map { item ->
            val prior = allocated[item.id].orEmpty()
            AllocatableReceiptItem(
                ReviewedReceiptItem(item.id, item.description, item.gross, item.gst, item.quantity, item.unitPrice),
                item.gross - prior.sumOf { it.grossCents },
                item.gst?.minus(prior.sumOf { it.gstCents ?: 0 })
            )
        }
    }
    override suspend fun invoices() = ledger.snapshot().invoices.values.toList()
    override suspend fun batches() = ledger.snapshot().batches.values.toList()
    override suspend fun createBatch(kind: BatchKind) = ledger.createBatch(kind)
    override suspend fun renameBatch(batchId: String, name: String) = ledger.renameBatch(batchId, name)
    override suspend fun deleteDraft(batchId: String) = ledger.deleteDraft(batchId)
    override suspend fun saveExpense(batchId: String, expense: Expense) = ledger.saveExpense(batchId, expense)
    override suspend fun removeExpense(batchId: String, expenseId: String) = ledger.removeExpense(batchId, expenseId)
    override suspend fun preview(document: DocumentRef, page: Int, masks: List<PageRect>): ByteArray {
        require(page >= 0); return documents.preview(document, page, masks)
    }
    override suspend fun accounts() = ledger.snapshot().accounts.toList()
    override suspend fun addAccount(name: String) = ledger.addAccount(name)
    override suspend fun transition(batchId: String, target: BatchState) = ledger.transition(batchId, target)
    override suspend fun recordedExport(batchId: String): ExportResult? = ledger.snapshot().exports[batchId]
    override suspend fun renameExport(batchId: String, name: String): ExportResult = ledger.renameExport(batchId, name)
    override suspend fun export(batchId: String): ExportResult = exportInternal(batchId, null)
    override suspend fun exportNamed(batchId: String, name: String): ExportResult = exportInternal(batchId, name.trim().also { require(it.length in 1..100 && it.none(Char::isISOControl)) })
    private suspend fun exportInternal(batchId: String, name: String?): ExportResult {
        val snapshot = ledger.snapshot()
        val batch = snapshot.batches.getValue(batchId)
        snapshot.exports[batchId]?.let { return it }
        require(batch.state == BatchState.DRAFT)
        val plans = ExportPlanner.plan(batch)
        val headers = config.headers(batch).toMap()
        val books = mutableListOf<DocumentRef>(); val pdfs = mutableListOf<DocumentRef>()
        for ((index, plan) in plans.withIndex()) {
            val bytes = config.template(batch.kind).use { XlsxWriter.write(it, batch.kind, plan, headers) }
            val entries = supportingEntries(plan, snapshot.invoices, index)
            books += bytes.inputStream().use { storage.store("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", it) }
            pdfs += documents.compileSupportingPdf(entries)
        }
        val result = ExportResult(books.toList(), pdfs.toList(), name ?: batch.name)
        ledger.recordExport(batch, result)
        return result
    }
}
/** Cumulative rounding reconciles vehicle GST with the workbook group total. */
fun supportingEntries(plan: WorkbookPlan, invoices: Map<String, Invoice>, index: Int): List<SupportingEntry> {
    var vehicleTax = 0L; var allocated = 0L
    return plan.expenses.mapIndexed { row, e ->
        val tax = when(e.kind) {
            ClaimKind.PERSONAL -> 0L
            ClaimKind.VEHICLE -> {
                vehicleTax = Math.addExact(vehicleTax, e.gstCents!!)
                val next = Finance.portion(vehicleTax, Finance.rate(e.businessPercent!!))
                (next - allocated).also { allocated = next }
            }
            else -> e.gstCents!!
        }
        SupportingEntry(invoices.getValue(e.invoiceId).document, "${index+1}-${row+1}", e.description, e.grossCents, tax, e.masks)
    }.also { require(Finance.sum(it.map { entry -> entry.claimGstCents }) == plan.totals.claimGst) }
}
