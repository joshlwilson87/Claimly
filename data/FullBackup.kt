package au.org.claimly.data

import au.org.claimly.contracts.*
import java.io.*
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Bounded portable snapshot. Restore adapters must publish the entire staged snapshot atomically. */
data class FullSnapshot(val ledger: LedgerState, val documents: Map<String, ByteArray>, val settings: ByteArray, val reminders: ByteArray)
object FullBackup {
    private const val LIMIT = 64 * 1024 * 1024
    private val magic = byteArrayOf(67,76,70,1)
    private fun crypto(password: CharArray, salt: ByteArray): EncryptedEnvelope {
        require(password.size in 12..1024)
        val spec = PBEKeySpec(password,salt,600_000,256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        return try { EncryptedEnvelope(SecretKeySpec(key,"AES"),LIMIT) } finally { key.fill(0) }
    }
    private fun validate(s: FullSnapshot) {
        val refs = s.ledger.invoices.values.map { it.document.id } + s.ledger.exports.values.flatMap { (it.workbooks + it.supportingPdfs).map { r -> r.id } }
        require(s.documents.keys.containsAll(refs)) { "Missing referenced document" }
        require(s.documents.size <= 10000)
        require(s.documents.keys.all { UUID.fromString(it).toString() == it })
        require(s.documents.values.all { it.isNotEmpty() && it.size <= 32*1024*1024 })
        require(s.settings.size <= 1024*1024 && s.reminders.size <= 1024*1024)
        require(s.ledger.batches.values.flatMap { it.expenses }.all { it.invoiceId in s.ledger.invoices })
        require(s.ledger.exports.keys.all { it in s.ledger.batches })
    }
    fun encode(s: FullSnapshot, password: CharArray): ByteArray {
        validate(s)
        val ledger = LedgerCodec.encode(s.ledger)
        require(ledger.size <= 32*1024*1024)
        require(ledger.size.toLong()+s.settings.size+s.reminders.size+s.documents.values.sumOf { it.size.toLong()+44 }+16 <= LIMIT)
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { d ->
            fun blob(b: ByteArray) { d.writeInt(b.size); d.write(b) }
            blob(ledger); blob(s.settings); blob(s.reminders); d.writeInt(s.documents.size)
            s.documents.toSortedMap().forEach { (id,b) -> d.writeUTF(id); blob(b) }
        }
        val plain = out.toByteArray(); val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        return try { magic+salt+crypto(password,salt).seal(plain,"full-backup:v1") } finally { plain.fill(0); ledger.fill(0) }
    }
    fun decode(bytes: ByteArray, password: CharArray): FullSnapshot {
        require(bytes.size in 49..(LIMIT+49) && bytes.copyOfRange(0,4).contentEquals(magic))
        val plain = crypto(password,bytes.copyOfRange(4,20)).open(bytes.copyOfRange(20,bytes.size),"full-backup:v1")
        return try { DataInputStream(plain.inputStream()).use { d ->
            fun blob(max:Int):ByteArray { val n=d.readInt(); require(n in 0..max && n<=d.available()); return ByteArray(n).also { d.readFully(it) } }
            val ledger=LedgerCodec.decode(blob(32*1024*1024)); val settings=blob(1024*1024); val reminders=blob(1024*1024)
            val count=d.readInt(); require(count in 0..10000); val docs=linkedMapOf<String,ByteArray>()
            repeat(count) { val id=d.readUTF(); require(id !in docs); docs[id]=blob(32*1024*1024) }
            require(d.read()==-1); FullSnapshot(ledger,docs,settings,reminders).also(::validate)
        } } finally { plain.fill(0) }
    }
}
