package au.org.claimly.core.tests
import au.org.claimly.core.*
import au.org.claimly.contracts.*
import au.org.claimly.export.*
fun main() {
 val invoice = Invoice("i",DocumentRef("d"),"Shop","2026-11-01",1000,100)
 val expenses = (1..3).map { Expense("e$it","i",ClaimKind.VEHICLE,"2026-11-01","Fuel",10,1,null,"50") }
 val plan = ExportPlanner.plan(Batch("b",BatchKind.MDBA,BatchState.DRAFT,expenses)).single()
 val entries = supportingEntries(plan,mapOf("i" to invoice),0)
 check(entries.map { it.claimGstCents } == listOf(1L,0L,1L))
 check(entries.map { it.reference } == listOf("1-1","1-2","1-3"))
 check(entries.all { it.document == invoice.document })
 check(entries.sumOf { it.claimGstCents } == plan.totals.claimGst)
 println("4 supporting entry checks passed")
}
