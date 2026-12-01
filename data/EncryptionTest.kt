package au.org.claimly.data
import javax.crypto.KeyGenerator
import java.nio.file.Files
fun main() {
 val key=KeyGenerator.getInstance("AES").apply{init(256)}.generateKey(); val e=EncryptedEnvelope(key,1024); val b="private invoice".toByteArray(); val c=e.seal(b,"a")
 check(e.open(c,"a").contentEquals(b)); check(!c.contentEquals(e.seal(b,"a"))); check(runCatching{e.open(c,"b")}.isFailure)
 check(runCatching{e.open(c.clone().apply{this[lastIndex]=(this[lastIndex].toInt() xor 1).toByte()},"a")}.isFailure)
 check(runCatching{e.seal(ByteArray(1025),"a")}.isFailure); check(runCatching{e.bounded(ByteArray(1025).inputStream())}.isFailure)
 val dir=Files.createTempDirectory("claimly-test").toFile(); try { val f=dir.resolve("test.enc"); e.write(f,b,"a"); check(e.read(f,"a").contentEquals(b)); e.write(f,byteArrayOf(2),"a"); check(e.read(f,"a").contentEquals(byteArrayOf(2))) } finally {dir.deleteRecursively()}
 println("8 encryption checks passed")
}
