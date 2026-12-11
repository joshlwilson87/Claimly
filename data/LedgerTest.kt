package au.org.claimly.data
import au.org.claimly.contracts.*
fun main() {
 val l = Ledger(MemoryLedger()); var checks = 0
 fun test(ok: Boolean) { check(ok); checks++ }
 fun reject(f: () -> Unit) { test(runCatching(f).isFailure) }
 val i = Invoice("i", DocumentRef("d"), "Shop", "2026-11-01", 1000, 90)
 l.saveInvoice(i); reject { l.saveInvoice(i.copy(id="other")) }
 l.registerItems("i", listOf(InvoiceItem("i","a",500,45)))
 val b = l.createBatch(BatchKind.MDBA); val c = l.createBatch(BatchKind.MDBA)
 val e = Expense("e","i",ClaimKind.EMPLOYMENT,"2026-11-01","Item",400,40,null,null,listOf(Allocation("a",400,40)))
 l.saveExpense(b.id,e); reject { l.saveExpense(c.id,e.copy(id="f")) }
 test(l.snapshot().batches.getValue(c.id).expenses.isEmpty())
 reject { l.saveExpense(c.id,e.copy(id="f",grossCents=700,gstCents=0,allocations=emptyList())) }
 reject { l.transition(b.id,BatchState.PAID) }
 reject { l.recordExport(b,ExportResult(listOf(DocumentRef("w")),listOf(DocumentRef("p")))) }
 l.recordExport(l.snapshot().batches.getValue(b.id),ExportResult(listOf(DocumentRef("w")),listOf(DocumentRef("p"))))
 val before = l.snapshot().batches.getValue(b.id)
 val oldExport = l.snapshot().exports.getValue(b.id)
 val renamed = l.renameExport(b.id," December MDBA ")
 test(renamed == oldExport.copy(name="December MDBA"))
 test(l.snapshot().batches.getValue(b.id) == before)
 test(l.snapshot().exports.getValue(b.id) == renamed)
 reject { l.renameExport(b.id,"  ") }
 reject { l.removeExpense(b.id,e.id) }
 l.transition(b.id,BatchState.DRAFT)
 test(l.snapshot().batches.getValue(b.id) == before.copy(state=BatchState.DRAFT))
 test(b.id !in l.snapshot().exports)
 reject { l.renameExport(b.id,"Draft") }
 l.saveExpense(b.id,e)
 val fresh = ExportResult(listOf(DocumentRef("w2")),listOf(DocumentRef("p2")),"Corrected")
 l.recordExport(l.snapshot().batches.getValue(b.id),fresh)
 test(l.snapshot().exports.getValue(b.id) == fresh)
 l.transition(b.id,BatchState.SUBMITTED)
 reject { l.transition(b.id,BatchState.DRAFT) }
 test(l.renameExport(b.id,"Submitted copy") == fresh.copy(name="Submitted copy"))
 test(l.snapshot().batches.getValue(b.id).state == BatchState.SUBMITTED)
 l.transition(b.id,BatchState.PAID)
 reject { l.transition(b.id,BatchState.DRAFT) }
 test(l.snapshot().batches.getValue(b.id).state == BatchState.PAID)
 reject { l.saveExpense(c.id,e.copy(id="f")) }; l.addAccount("Other"); reject { l.addAccount("other") }
 println("$checks ledger checks passed")
}
