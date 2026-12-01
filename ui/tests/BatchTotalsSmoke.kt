package au.org.claimly.ui
import au.org.claimly.contracts.*
fun main(){
 val e=Expense("e","i",ClaimKind.VEHICLE,"2026-12-01","Fuel",11000,1000,null,"50")
 val b=Batch("b",BatchKind.MDBA,BatchState.DRAFT,listOf(e,e.copy(id="f",kind=ClaimKind.EMPLOYMENT,grossCents=500,gstCents=null,businessPercent=null)))
 check(summarizeBatch(b)==BatchTotals(11500,1000,1,1))
 check(summarizeBatch(b.copy(expenses=emptyList()))==BatchTotals(0,0,0,0))
 check(summarizeBatch(b.copy(expenses=listOf(e.copy(gstCents=0))))==BatchTotals(11000,0,0,1))
 println("3 batch summary checks passed")
}
