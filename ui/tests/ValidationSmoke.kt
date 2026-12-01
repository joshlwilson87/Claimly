package au.org.claimly.ui
import au.org.claimly.contracts.*
fun main() {
 val i=Invoice("i",DocumentRef("d"),"Shop","2026-12-01",1000,100)
 val b=Batch("b",BatchKind.MDBA,BatchState.DRAFT,emptyList())
 check(invoiceIssues("Shop",i.date,"10","1").isEmpty())
 check(invoiceIssues("","2026-02-30","10","11").size==3)
 fun issues(g:String="10",k:ClaimKind=ClaimKind.EMPLOYMENT,p:String="",batch:Batch?=b)=expenseIssues(i,1000,batch,k,"Shop",g,"1",null,emptyList(),p)
 check(issues().isEmpty()); check(issues("11").isNotEmpty()); check(issues(batch=b.copy(state=BatchState.PAID)).isNotEmpty()); check(issues(k=ClaimKind.VEHICLE,p="50").isEmpty()); check(issues(k=ClaimKind.VEHICLE,p="101").isNotEmpty()); check(issues(k=ClaimKind.REIMBURSEMENT).size==2)
 println("8 checks passed")
}
