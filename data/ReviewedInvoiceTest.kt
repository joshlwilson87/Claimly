package au.org.claimly.data
import au.org.claimly.contracts.*
fun main() {
 val ledger = Ledger(MemoryLedger())
 val invoice = Invoice("i",DocumentRef("d"),"Shop","2026-11-01",1000,100)
 val item = InvoiceItem("i","a",600,60)
 check(runCatching { ledger.saveReviewedInvoice(invoice,listOf(item,item)) }.isFailure)
 check(ledger.snapshot().invoices.isEmpty())
 check(runCatching { ledger.saveReviewedInvoice(invoice,listOf(item.copy(gross=1001))) }.isFailure)
 check(ledger.snapshot().items.isEmpty())
 ledger.saveReviewedInvoice(invoice,listOf(item))
 check(ledger.snapshot().invoices["i"] == invoice && ledger.snapshot().items == listOf(item))
 ledger.saveReviewedInvoice(invoice,listOf(item))
 check(ledger.snapshot().items.size == 1)
 println("6 reviewed invoice checks passed")
}
