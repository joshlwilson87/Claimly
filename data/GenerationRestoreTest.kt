package au.org.claimly.data
import java.nio.file.Files
import javax.crypto.KeyGenerator
fun main() {
 val root=Files.createTempDirectory("claimly-gen").toFile()
 try {
  val target=GenerationRestore(root,EncryptedEnvelope(KeyGenerator.getInstance("AES").apply{init(256)}.generateKey()))
  val snapshot=FullSnapshot(LedgerState(),emptyMap(),byteArrayOf(1),byteArrayOf())
  check(target.active()==null)
  target.stage(snapshot).use { it.publish() }
  val first=target.active()!!
  check(target.readLedger(first)==snapshot.ledger)
  target.stage(snapshot).use { check(target.active()==first) }
  check(root.listFiles()!!.count{it.isDirectory}==1)
  target.stage(snapshot).use { it.publish() }
  check(target.active()!=first && first.exists())
  println("5 generation checks passed")
 } finally { root.deleteRecursively() }
}
