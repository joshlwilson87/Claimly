package au.org.claimly.data
import au.org.claimly.contracts.*
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec
fun main() {
 val dir=Files.createTempDirectory("restore-test").toFile()
 try {
 val file=dir.resolve("active.enc"); val store=RestoreStore(file,EncryptedEnvelope(SecretKeySpec(ByteArray(32),"AES"),65*1024*1024)); val pw="synthetic-password".toCharArray()
 val s=FullSnapshot(LedgerState(),emptyMap(),byteArrayOf(1),byteArrayOf())
 val b=FullBackup.encode(s,pw); store.restore(b,pw); check(store.inspect(pw).settings.contentEquals(s.settings))
 val before=file.readBytes(); check(runCatching { store.restore(b,"incorrect-password".toCharArray()) }.isFailure); check(file.readBytes().contentEquals(before))
 val invalid=s.copy(ledger=LedgerState(batches=mapOf("b" to Batch("b",BatchKind.MDBA,BatchState.PAID,emptyList()))))
 check(runCatching { store.restore(FullBackup.encode(invalid,pw),pw) }.isFailure); check(file.readBytes().contentEquals(before))
 store.restore(FullBackup.encode(s.copy(settings=byteArrayOf(2)),pw),pw); check(store.inspect(pw).settings.contentEquals(byteArrayOf(2)))
 println("6 restore checks passed")
 } finally { dir.deleteRecursively() }
}
