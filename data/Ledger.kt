package au.org.claimly.data

import au.org.claimly.contracts.*
import au.org.claimly.core.Finance
import java.time.LocalDate
import java.util.UUID

/** Transactional domain layer. Store implementations must serialize writes and roll back on failure. */
data class InvoiceItem(
    val invoiceId: String, val id: String, val gross: Long, val gst: Long?,
    val description: String = "", val quantity: String? = null, val unitPrice: String? = null,
    val adjustment: Boolean = false
)
data class LedgerState(val invoices: Map<String, Invoice> = emptyMap(), val batches: Map<String, Batch> = emptyMap(), val items: List<InvoiceItem> = emptyList(), val exports: Map<String, ExportResult> = emptyMap(), val accounts: Set<String> = setOf("General", "Youth", "Production", "QuHACKK"))
interface LedgerStore {
    fun read(): LedgerState
    fun update(change: (LedgerState) -> LedgerState): LedgerState
}
/** Test adapter only; production must provide durable transactional storage. */
class MemoryLedger : LedgerStore {
    private var state = LedgerState()
    @Synchronized override fun read() = state
    @Synchronized override fun update(change: (LedgerState) -> LedgerState): LedgerState { state = change(state); return state }
}
class Ledger(private val store: LedgerStore) {
    fun snapshot() = store.read()
    private fun validatedInvoice(s: LedgerState, invoice: Invoice): LedgerState {
        require(invoice.id.isNotBlank() && invoice.document.id.isNotBlank() && invoice.merchant.isNotBlank())
        LocalDate.parse(invoice.date)
        invoice.details.abn?.let { require(it.matches(Regex("[0-9]{11}"))) }
        invoice.details.number?.let { require(it.length in 1..80) }
        invoice.details.paymentMethod?.let { require(it in setOf("eftpos", "visa", "mastercard", "amex", "credit card", "debit card", "cash", "paypal")) }
        val existing = s.invoices[invoice.id]
        require(existing == null || existing == invoice) { "Invoice is immutable" }
        require(s.invoices.values.none { it.id != invoice.id && it.document == invoice.document }) { "Duplicate document" }
        Finance.validateInvoice(invoice, emptyList())
        return s.copy(invoices = s.invoices + (invoice.id to invoice))
    }
    fun saveInvoice(invoice: Invoice) { store.update { validatedInvoice(it, invoice) } }
    private fun validatedItems(s: LedgerState, invoiceId: String, items: List<InvoiceItem>): LedgerState {
        val invoice = s.invoices.getValue(invoiceId)
        val previous = s.items.filter { it.invoiceId == invoiceId }
        if (previous == items) return s
        require(s.batches.values.flatMap { it.expenses }.none { it.invoiceId == invoiceId })
        require(items.map { it.id }.distinct().size == items.size)
        require(items.all {
            it.invoiceId == invoiceId && it.id.isNotBlank() && it.description.length <= 240 &&
                (if (it.adjustment) it.gross != 0L && it.gst == null
                 else it.gross > 0 && (it.gst == null || it.gst in 0..it.gross)) &&
                (it.quantity == null || it.quantity.length <= 24 && it.quantity.toBigDecimalOrNull()?.signum() == 1) &&
                (it.unitPrice == null || it.unitPrice.length <= 24 && it.unitPrice.toBigDecimalOrNull()?.signum() in 0..1)
        })
        val net = items.fold(java.math.BigInteger.ZERO) { amount, item -> amount + item.gross.toBigInteger() }
        require(net <= invoice.grossCents.toBigInteger()) { "Reviewed items exceed the receipt total" }
        invoice.gstCents?.let { require(Finance.sum(items.map { it.gst ?: 0 }) <= it) }
        return s.copy(items = s.items.filterNot { it.invoiceId == invoiceId } + items)
    }
    fun registerItems(invoiceId: String, items: List<InvoiceItem>) { store.update { validatedItems(it, invoiceId, items.toList()) } }
    fun saveReviewedInvoice(invoice: Invoice, items: List<InvoiceItem>) {
        store.update { validatedItems(validatedInvoice(it, invoice), invoice.id, items.toList()) }
    }
    fun createBatch(kind: BatchKind): Batch {
        val b = Batch(UUID.randomUUID().toString(), kind, BatchState.DRAFT, emptyList())
        store.update { it.copy(batches = it.batches + (b.id to b)) }; return b
    }
    fun renameBatch(id: String, name: String) { store.update { s ->
        val clean = name.trim()
        require(clean.length in 1..100 && clean.none(Char::isISOControl))
        val batch = s.batches.getValue(id)
        val export = s.exports[id]
        s.copy(batches = s.batches + (id to batch.copy(name = clean)),
            exports = if (export == null) s.exports else s.exports + (id to export.copy(name = clean)))
    } }
    fun deleteDraft(id: String) { store.update { s ->
        require(s.batches.getValue(id).state == BatchState.DRAFT) { "Only drafts can be deleted." }
        require(id !in s.exports)
        s.copy(batches = s.batches - id)
    } }
    fun saveExpense(batchId: String, expense: Expense) { store.update { s ->
        val b = s.batches.getValue(batchId); require(b.state == BatchState.DRAFT)
        require((b.kind == BatchKind.REIMBURSEMENT) == (expense.kind == ClaimKind.REIMBURSEMENT))
        require(expense.kind != ClaimKind.REIMBURSEMENT || expense.account in s.accounts)
        require(s.batches.values.none { it.id != batchId && it.expenses.any { e -> e.id == expense.id } })
        val updated = b.copy(expenses = b.expenses.filterNot { it.id == expense.id } + expense.copy(allocations = expense.allocations.toList(), masks = expense.masks.toList()))
        val batches = s.batches + (batchId to updated)
        val all = batches.values.flatMap { it.expenses }.filter { it.invoiceId == expense.invoiceId }
        val invoice = s.invoices.getValue(expense.invoiceId)
        Finance.validateInvoice(invoice, all)
        require(invoice.gstCents != null || all.none { (it.gstCents ?: 0) > 0 }) { "Confirm invoice GST first" }
        all.flatMap { it.allocations }.groupBy { it.itemId }.forEach { (id, allocations) ->
            val item = s.items.single { it.invoiceId == invoice.id && it.id == id }
            require(!item.adjustment)
            require(Finance.sum(allocations.map { it.grossCents }) <= item.gross)
            require(Finance.sum(allocations.map { it.gstCents ?: 0 }) <= (item.gst ?: 0))
        }
        s.copy(batches = batches)
    } }
    fun removeExpense(batchId: String, id: String) { store.update { s ->
        val b = s.batches.getValue(batchId); require(b.state == BatchState.DRAFT)
        s.copy(batches = s.batches + (batchId to b.copy(expenses = b.expenses.filterNot { it.id == id })))
    } }
    fun recordExport(expected: Batch, result: ExportResult) { store.update { s ->
        val b = s.batches.getValue(expected.id)
        require(b == expected && b.state == BatchState.DRAFT && b.expenses.isNotEmpty())
        require(result.workbooks.isNotEmpty() && result.workbooks.size == result.supportingPdfs.size)
        s.copy(batches = s.batches + (b.id to b.copy(state = BatchState.EXPORTED, name = result.name ?: b.name)), exports = s.exports + (b.id to result.copy(workbooks = result.workbooks.toList(), supportingPdfs = result.supportingPdfs.toList())))
    } }
    fun renameExport(id: String, name: String): ExportResult {
        val clean = name.trim()
        require(clean.length in 1..100 && clean.none(Char::isISOControl))
        return store.update { s ->
            require(s.batches.getValue(id).state != BatchState.DRAFT)
            val existing = s.exports.getValue(id)
            s.copy(batches = s.batches + (id to s.batches.getValue(id).copy(name = clean)), exports = s.exports + (id to existing.copy(name = clean)))
        }.exports.getValue(id)
    }
    fun transition(id: String, target: BatchState) { store.update { s ->
        val b = s.batches.getValue(id)
        require((b.state == BatchState.EXPORTED && target in setOf(BatchState.DRAFT, BatchState.SUBMITTED)) || (b.state == BatchState.SUBMITTED && target == BatchState.PAID)) { "This claim cannot change to that status." }
        s.copy(batches = s.batches + (id to b.copy(state = target)),
            exports = if (target == BatchState.DRAFT) s.exports - id else s.exports)
    } }
    fun addAccount(name: String) { store.update { s -> val n = name.trim(); require(n.isNotEmpty()); require(s.accounts.none { it.equals(n, true) }); s.copy(accounts = s.accounts + n) } }
}
