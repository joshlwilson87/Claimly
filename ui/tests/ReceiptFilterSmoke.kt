package au.org.claimly.ui
import au.org.claimly.contracts.*
fun main() {
 val a=Invoice("a",DocumentRef("a"),"Office Works","2026-11-01",1000,90)
 val b=Invoice("b",DocumentRef("b"),"Fuel","2026-11-02",2000,180)
 val e=Expense("e","a",ClaimKind.EMPLOYMENT,a.date,"Paper",500,45,null,null)
 val batch=Batch("b",BatchKind.MDBA,BatchState.DRAFT,listOf(e))
 val all=listOf(a,b); val batches=listOf(batch)
 check(filterReceipts(all,batches,"",ReceiptStatus.ALL)==listOf(b,a))
 check(filterReceipts(all,batches,"OFFICE 10.00",ReceiptStatus.ALL)==listOf(a))
 check(filterReceipts(all,batches,"",ReceiptStatus.PARTIAL)==listOf(a))
 check(filterReceipts(all,batches,"",ReceiptStatus.UNALLOCATED)==listOf(b))
 check(filterReceipts(all,batches,"",ReceiptStatus.ALLOCATED).isEmpty())
 check(filterReceipts(all,listOf(batch.copy(expenses=listOf(e,e.copy(id="e2")))),"",ReceiptStatus.ALLOCATED)==listOf(a))
 println("6 receipt filter checks passed")
}
