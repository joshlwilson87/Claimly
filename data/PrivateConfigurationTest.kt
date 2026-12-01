package au.org.claimly.data
import au.org.claimly.contracts.*
import javax.crypto.spec.SecretKeySpec
import java.nio.file.Files
fun main() {
 val dir=Files.createTempDirectory("claimly-config").toFile()
 try {
  val key=SecretKeySpec(ByteArray(32){7},"AES")
  val config=PrivateConfiguration(dir,EncryptedEnvelope(key))
  check(config.settings()==PrivateSettings())
  config.save(PrivateSettings("66.13",true))
  check(PrivateConfiguration(dir,EncryptedEnvelope(key)).settings()==PrivateSettings("66.13",true))
  check(runCatching { PrivateSettings("101") }.isFailure)
  check(runCatching { config.importTemplate(BatchKind.MDBA,byteArrayOf(1).inputStream(),false) }.isFailure)
  check(runCatching { config.importTemplate(BatchKind.MDBA,byteArrayOf(1).inputStream(),true) }.isFailure && !config.hasTemplate(BatchKind.MDBA))
  check(runCatching { PrivateConfiguration(dir,EncryptedEnvelope(SecretKeySpec(ByteArray(32),"AES"))).settings() }.isFailure)
  config.save(PrivateSettings("66.13",true,true))
  check(config.settings().setupCompleted)
  val old=java.io.ByteArrayOutputStream(); java.io.DataOutputStream(old).use { it.writeInt(1); it.writeBoolean(false); it.writeBoolean(true) }
  EncryptedEnvelope(key).write(java.io.File(dir,"settings.enc"),old.toByteArray(),"settings:v1")
  check(config.settings()==PrivateSettings(null,true,false))
  config.save(PrivateSettings(appLockEnabled=true))
  check(config.settings().appLockEnabled)
  val v2=java.io.ByteArrayOutputStream(); java.io.DataOutputStream(v2).use { it.writeInt(2); it.writeBoolean(false); it.writeBoolean(false); it.writeBoolean(true) }
  EncryptedEnvelope(key).write(java.io.File(dir,"settings.enc"),v2.toByteArray(),"settings:v1")
  check(config.settings()==PrivateSettings(setupCompleted=true))
  println("10 checks passed")
 } finally { dir.deleteRecursively() }
}
