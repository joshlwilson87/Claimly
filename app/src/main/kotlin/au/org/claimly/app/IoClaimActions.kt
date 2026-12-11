package au.org.claimly.app
import au.org.claimly.contracts.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
/** Keep blocking ledger, storage and export operations off Compose's main dispatcher. */
class IoClaimActions(private val delegate: ClaimActions, private val services: RuntimeServices? = null): ClaimActions {
 private suspend fun <T> call(operation: suspend () -> T): T =
     if (services != null) services.access(operation) else withContext(Dispatchers.IO) { operation() }

 override suspend fun importDocument(mimeType:String,input:InputStream)=call{delegate.importDocument(mimeType,input)}
 override suspend fun extract(document:DocumentRef)=call{delegate.extract(document)}
 override suspend fun saveInvoice(invoice:Invoice)=call{delegate.saveInvoice(invoice)}
 override suspend fun saveReviewedInvoice(invoice: Invoice, items: List<ReviewedReceiptItem>) =
     call { delegate.saveReviewedInvoice(invoice, items) }
 override suspend fun receiptItems(invoiceId: String) = call { delegate.receiptItems(invoiceId) }
 override suspend fun invoices()=call{delegate.invoices()}
 override suspend fun batches()=call{delegate.batches()}
 override suspend fun createBatch(kind:BatchKind)=call{delegate.createBatch(kind)}
 override suspend fun renameBatch(batchId:String,name:String)=call{delegate.renameBatch(batchId,name)}
 override suspend fun deleteDraft(batchId:String)=call{delegate.deleteDraft(batchId)}
 override suspend fun saveExpense(batchId:String,expense:Expense)=call{delegate.saveExpense(batchId,expense)}
 override suspend fun removeExpense(batchId:String,expenseId:String)=call{delegate.removeExpense(batchId,expenseId)}
 override suspend fun preview(document:DocumentRef,page:Int,masks:List<PageRect>)=call{delegate.preview(document,page,masks)}
 override suspend fun recordedExport(batchId:String)=call{delegate.recordedExport(batchId)}
 override suspend fun renameExport(batchId:String,name:String)=call{delegate.renameExport(batchId,name)}
 override suspend fun exportNamed(batchId:String,name:String)=call{delegate.exportNamed(batchId,name)}
 override suspend fun export(batchId:String)=call{delegate.export(batchId)}
 override suspend fun transition(batchId:String,target:BatchState)=call{delegate.transition(batchId,target)}
 override suspend fun accounts()=call{delegate.accounts()}
 override suspend fun addAccount(name:String)=call{delegate.addAccount(name)}
}
