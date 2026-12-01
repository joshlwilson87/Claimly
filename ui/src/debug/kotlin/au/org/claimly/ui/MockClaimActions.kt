package au.org.claimly.ui

import au.org.claimly.contracts.*
import java.io.InputStream
import java.util.UUID

/** In-memory debug fixture only. Never bind in production. Calls are serialized by the UI. */
class MockClaimActions : ClaimActions {
    private val docs = mutableMapOf<DocumentRef, ByteArray>()
    private val receipts = linkedMapOf<String, Invoice>()
    private val claims = linkedMapOf<String, Batch>()
    private val names = mutableListOf("General", "Youth", "Production", "QuHACKK")
    private fun id() = UUID.randomUUID().toString()
    private fun batch(id: String) = requireNotNull(claims[id]) { "Unknown batch" }
    private fun draft(id: String) = batch(id).also { require(it.state == BatchState.DRAFT) }
    override suspend fun importDocument(mimeType: String, input: InputStream): DocumentRef {
        require(mimeType == "application/pdf" || mimeType.startsWith("image/"))
        return DocumentRef(id()).also { docs[it] = input.readBytes() }
    }
    override suspend fun extract(document: DocumentRef): Extraction {
        require(document in docs)
        return Extraction(listOf(Candidate(5500L), Candidate(5000L)), listOf(Candidate(500L)), listOf(Candidate("2026-11-20")), listOf(Candidate("Demo supplier")), emptyList(), listOf("Synthetic extraction — debug only"))
    }
    override suspend fun saveInvoice(invoice: Invoice) { require(invoice.document in docs); require(invoice.grossCents >= 0); receipts[invoice.id] = invoice }
    override suspend fun invoices() = receipts.values.toList()
    override suspend fun batches() = claims.values.toList()
    override suspend fun createBatch(kind: BatchKind) = Batch(id(),kind,BatchState.DRAFT,emptyList()).also { claims[it.id] = it }
    override suspend fun saveExpense(batchId: String, expense: Expense) {
        val b = draft(batchId)
        val invoice = requireNotNull(receipts[expense.invoiceId])
        require((b.kind == BatchKind.REIMBURSEMENT) == (expense.kind == ClaimKind.REIMBURSEMENT))
        val others = claims.values.flatMap { it.expenses }.filter { it.invoiceId == invoice.id && it.id != expense.id }
        require(expense.grossCents > 0 && expense.grossCents <= invoice.grossCents - others.sumOf { it.grossCents })
        require(expense.gstCents == null || expense.gstCents in 0..expense.grossCents)
        claims[batchId] = b.copy(expenses = b.expenses.filterNot { it.id == expense.id } + expense)
    }
    override suspend fun removeExpense(batchId: String, expenseId: String) { val b = draft(batchId); claims[batchId] = b.copy(expenses = b.expenses.filterNot { it.id == expenseId }) }
    override suspend fun preview(document: DocumentRef, page: Int, masks: List<PageRect>): ByteArray {
        require(page == 0); require(masks.isEmpty()) { "Mock cannot render masks" }
        return requireNotNull(docs[document]).copyOf()
    }
    override suspend fun export(batchId: String): ExportResult { draft(batchId); error("Mock export deliberately disabled: no real files generated") }
    override suspend fun transition(batchId: String, target: BatchState) {
        val b = batch(batchId)
        require((b.state == BatchState.EXPORTED && target in listOf(BatchState.DRAFT,BatchState.SUBMITTED)) || (b.state == BatchState.SUBMITTED && target == BatchState.PAID))
        claims[batchId] = b.copy(state = target)
    }
    override suspend fun accounts() = names.toList()
    override suspend fun addAccount(name: String) { require(name.isNotBlank()); require(names.none { it.equals(name.trim(),true) }); names.add(name.trim()) }
    suspend fun seed() {
        val ref = importDocument("image/png", java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=")))
        saveInvoice(Invoice(id(),ref,"Demo supplier","2026-11-20",5500,500))
        createBatch(BatchKind.MDBA); createBatch(BatchKind.REIMBURSEMENT)
    }
}
