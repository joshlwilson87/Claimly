package au.org.claimly.core.tests
import au.org.claimly.core.*
import au.org.claimly.contracts.*
import java.time.LocalDate
fun main() {
    fun e(id:String,date:String) = Expense(id,"i",ClaimKind.VEHICLE,date,"fuel",5,1,null,"50")
    val b = Batch("b",BatchKind.MDBA,BatchState.PAID,listOf(e("a","2026-06-30"),e("b","2026-07-01")))
    val a = Reporting.summarize(Reporting.Year(2025),listOf(b)).byState.getValue(BatchState.PAID)
    val c = Reporting.summarize(Reporting.Year(2026),listOf(b)).byState.getValue(BatchState.PAID)
    check(a.gross == 5L && c.gross == 5L)
    check(a.employment+c.employment == 5L)
    check(a.claimGst+c.claimGst == 1L)
    check(Reporting.summarize(Reporting.Year(2026),listOf(b)).byState.getValue(BatchState.DRAFT).gross == 0L)
    val r = ExpenseReminder("r","Phone",LocalDate.parse("2024-01-31"),1)
    val feb = r.acknowledge(r.anchor)
    check(feb.nextDue() == LocalDate.parse("2024-02-29"))
    check(feb.acknowledge(feb.nextDue()!!).nextDue() == LocalDate.parse("2024-03-31"))
    check(feb.isDue(LocalDate.parse("2024-03-01")))
    check(!feb.copy(enabled=false).isDue(LocalDate.parse("2024-03-01")))
    check(runCatching { feb.acknowledge(r.anchor) }.isFailure)
    println("9 checks passed")
}
