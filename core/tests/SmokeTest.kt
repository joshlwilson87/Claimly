package au.org.claimly.core
import au.org.claimly.contracts.*
import au.org.claimly.export.*
fun main() {
    fun e(id:String, kind:ClaimKind=ClaimKind.VEHICLE, rate:String="66.13")=Expense(id,"invoice",kind,"2026-11-01","Test",11000,1000,if(kind==ClaimKind.REIMBURSEMENT) "General" else null,rate)
    val v=e("v"); val t=Finance.totals(listOf(v)); check(t.employment==7274L); check(t.personal==3726L); check(t.claimGst==661L)
    check(Finance.totals(listOf(e("p",ClaimKind.PERSONAL))).claimGst==0L)
    check(runCatching { Finance.validate(v.copy(gstCents=null)) }.isFailure)
    check(runCatching { Finance.validate(v.copy(businessPercent="101")) }.isFailure)
    val inv=Invoice("invoice",DocumentRef("doc"),"Test","2026-11-01",11000,1000)
    check(runCatching { Finance.validateInvoice(inv,listOf(v,v.copy(id="v2"))) }.isFailure)
    val p=ExportPlanner.plan(Batch("b",BatchKind.MDBA,BatchState.DRAFT,listOf(v,e("v2",rate="50"))))
    check(p.size==2); check(p.first().cells["P13"]==CellValue.Number(java.math.BigDecimal("110.00")))
    check(ExportPlanner.plan(Batch("b",BatchKind.REIMBURSEMENT,BatchState.DRAFT,(1..32).map { e("$it",ClaimKind.REIMBURSEMENT) })).map { it.expenses.size }==listOf(31,1))
    check(runCatching { ExportPlanner.plan(Batch("b",BatchKind.REIMBURSEMENT,BatchState.DRAFT,listOf(v))) }.isFailure)
    check(ExportPlanner.plan(Batch("b",BatchKind.MDBA,BatchState.DRAFT,(1..86).map { e("$it") })).size==2)
    println("11 Kotlin checks passed")
}
