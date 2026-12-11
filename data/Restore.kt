package au.org.claimly.data

import au.org.claimly.contracts.*
import au.org.claimly.core.Finance
import java.io.File
import java.time.LocalDate

/** Single encrypted snapshot publication; use a dedicated file, not the existing Room database. */
class RestoreStore(private val file: File, private val envelope: EncryptedEnvelope) {
    @Synchronized fun inspect(password: CharArray): FullSnapshot = FullBackup.decode(envelope.read(file,"restore:v1"),password)
    @Synchronized fun restore(backup: ByteArray, password: CharArray) {
        val candidate = FullBackup.decode(backup,password)
        validateLedger(candidate.ledger)
        // Publish only after authentication and validation; existing file survives failed staging.
        envelope.write(file,backup,"restore:v1")
    }
    companion object {
        fun validateLedger(s: LedgerState) {
            require(s.invoices.all { (id,i) -> id == i.id })
            require(s.batches.all { (id,b) -> id == b.id })
            require(s.invoices.values.map { it.document }.distinct().size == s.invoices.size)
            val replay = Ledger(MemoryLedger())
            s.invoices.values.forEach(replay::saveInvoice)
            require(s.items.all { it.invoiceId in s.invoices })
            s.items.groupBy { it.invoiceId }.forEach(replay::registerItems)
            val expenses = s.batches.values.flatMap { it.expenses }
            require(expenses.map { it.id }.distinct().size == expenses.size)
            require(expenses.all { it.invoiceId in s.invoices })
            s.invoices.values.forEach { i ->
                val es = expenses.filter { it.invoiceId == i.id }
                Finance.validateInvoice(i,es)
                require(i.gstCents != null || es.none { (it.gstCents ?: 0)>0 })
                es.flatMap { it.allocations }.groupBy { it.itemId }.forEach { (id,a) ->
                    val item = s.items.single { it.invoiceId == i.id && it.id == id }
                    require(!item.adjustment)
                    require(Finance.sum(a.map { it.grossCents }) <= item.gross)
                    require(Finance.sum(a.map { it.gstCents ?: 0 }) <= (item.gst ?: 0))
                }
            }
            s.batches.values.forEach { b ->
                require(b.name == null || b.name.length in 1..100 && b.name.none(Char::isISOControl))
                require(b.expenses.all { (it.kind == ClaimKind.REIMBURSEMENT) == (b.kind == BatchKind.REIMBURSEMENT) })
                require(b.expenses.all { it.kind != ClaimKind.REIMBURSEMENT || it.account in s.accounts })
                val export = s.exports[b.id]
                if (b.state == BatchState.DRAFT) require(export == null) else {
                    require(b.expenses.isNotEmpty() && export != null && export.workbooks.isNotEmpty() && export.workbooks.size == export.supportingPdfs.size)
                }
            }
            require(s.exports.keys.all { it in s.batches })
        }
    }
}
