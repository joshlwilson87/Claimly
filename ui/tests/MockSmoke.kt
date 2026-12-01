package au.org.claimly.ui
import au.org.claimly.contracts.*
import kotlin.coroutines.*
fun main() {
    suspend {
        val m=MockClaimActions(); m.seed()
        check(m.invoices().size==1); check(m.batches().size==2)
        val i=m.invoices().single(); val b=m.batches().first()
        val e=Expense("e",i.id,ClaimKind.EMPLOYMENT,i.date,"Demo",3000,200,null,null)
        m.saveExpense(b.id,e); check(m.batches().first().expenses.single()==e)
        check(runCatching { m.saveExpense(b.id,e.copy(id="e2")) }.isFailure)
        check(runCatching { m.export(b.id) }.isFailure)
        m.removeExpense(b.id,e.id); check(m.batches().first().expenses.isEmpty())
        m.addAccount("Other"); check("Other" in m.accounts()); check(runCatching { m.addAccount("other") }.isFailure)
        println("8 mock checks passed")
    }.startCoroutine(object:Continuation<Unit>{override val context=EmptyCoroutineContext; override fun resumeWith(result:Result<Unit>){result.getOrThrow()}})
}
