package au.org.claimly.app
import au.org.claimly.contracts.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
/** Keep blocking ledger, storage and export operations off Compose's main dispatcher. */
class IoClaimActions(private val delegate: ClaimActions): ClaimActions {
 override suspend fun importDocument(mimeType:String,input:InputStream)=withContext(Dispatchers.IO){delegate.importDocument(mimeType,input)}
 override suspend fun extract(document:DocumentRef)=withContext(Dispatchers.IO){delegate.extract(document)}
 override suspend fun saveInvoice(invoice:Invoice)=withContext(Dispatchers.IO){delegate.saveInvoice(invoice)}
 override suspend fun invoices()=withContext(Dispatchers.IO){delegate.invoices()}
 override suspend fun batches()=withContext(Dispatchers.IO){delegate.batches()}
 override suspend fun createBatch(kind:BatchKind)=withContext(Dispatchers.IO){delegate.createBatch(kind)}
 override suspend fun saveExpense(batchId:String,expense:Expense)=withContext(Dispatchers.IO){delegate.saveExpense(batchId,expense)}
 override suspend fun removeExpense(batchId:String,expenseId:String)=withContext(Dispatchers.IO){delegate.removeExpense(batchId,expenseId)}
 override suspend fun preview(document:DocumentRef,page:Int,masks:List<PageRect>)=withContext(Dispatchers.IO){delegate.preview(document,page,masks)}
 override suspend fun export(batchId:String)=withContext(Dispatchers.IO){delegate.export(batchId)}
 override suspend fun transition(batchId:String,target:BatchState)=withContext(Dispatchers.IO){delegate.transition(batchId,target)}
 override suspend fun accounts()=withContext(Dispatchers.IO){delegate.accounts()}
 override suspend fun addAccount(name:String)=withContext(Dispatchers.IO){delegate.addAccount(name)}
}
