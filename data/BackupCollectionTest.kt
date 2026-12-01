package au.org.claimly.data
import au.org.claimly.contracts.*
import java.io.*
import java.util.UUID
import kotlin.coroutines.*
fun main() {
 val id=UUID.randomUUID().toString(); val ref=DocumentRef(id)
 val state=LedgerState(invoices=mapOf("i" to Invoice("i",ref,"Test","2026-01-01",100,0)))
 var missing=false; var reads=0
 val storage=object:DocumentAccess {
  override suspend fun store(mimeType:String,input:InputStream):DocumentRef=error("not used")
  override suspend fun read(ref:DocumentRef):InputStream { reads++; check(!missing); return byteArrayOf(1,2,3).inputStream() }
 }
 suspend fun test() {
  val c=BackupCollection(storage); val settings=byteArrayOf(4)
  val s=c.collect(state,settings,byteArrayOf(5)); check(s.ledger==state); check(s.documents.getValue(id).contentEquals(byteArrayOf(1,2,3))); check(reads==1)
  settings[0]=0; check(s.settings[0]==4.toByte())
  val pw="synthetic-password".toCharArray(); check(FullBackup.decode(FullBackup.encode(s,pw),pw).ledger==state)
  missing=true; check(runCatching { c.collect(state,settings,byteArrayOf()) }.isFailure)
  println("6 backup collection checks passed")
 }
 ::test.startCoroutine(object:Continuation<Unit>{override val context=EmptyCoroutineContext; override fun resumeWith(result:Result<Unit>) { result.getOrThrow() }})
}
