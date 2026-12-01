package au.org.claimly.data

import au.org.claimly.contracts.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Bounded authenticated envelope. No plaintext returned before tag verification. */
class EncryptedEnvelope(private val key: SecretKey, private val limit: Int = 32 * 1024 * 1024) {
    private val random = SecureRandom()
    private fun cipher(mode: Int, nonce: ByteArray, context: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(128, nonce)); updateAAD(context.toByteArray(Charsets.UTF_8))
    }
    fun bounded(input: InputStream, max: Int = limit): ByteArray {
        val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
        while (true) { val n = input.read(buffer); if (n < 0) break; require(n <= max - out.size()) { "Size limit exceeded" }; out.write(buffer, 0, n) }
        return out.toByteArray()
    }
    fun seal(bytes: ByteArray, context: String): ByteArray {
        require(bytes.size <= limit)
        val encrypt = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key); updateAAD(context.toByteArray(Charsets.UTF_8))
        }
        val nonce = encrypt.iv; require(nonce.size == 12)
        return byteArrayOf(1) + nonce + encrypt.doFinal(bytes)
    }
    fun open(bytes: ByteArray, context: String): ByteArray {
        require(bytes.size in 29..(limit+29) && bytes[0] == 1.toByte())
        return cipher(Cipher.DECRYPT_MODE, bytes.copyOfRange(1,13), context).doFinal(bytes,13,bytes.size-13)
    }
    fun read(file: File, context: String): ByteArray = file.inputStream().use { open(bounded(it,limit+29),context) }
    fun write(file: File, bytes: ByteArray, context: String) {
        val encrypted = seal(bytes,context); val parent = file.absoluteFile.parentFile
        require(parent.isDirectory || parent.mkdirs()); val temp = File.createTempFile(".claimly-", ".tmp", parent)
        try { FileOutputStream(temp).use { it.write(encrypted); it.fd.sync() }; Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING) } finally { temp.delete() }
    }
}
class EncryptedDocumentStore(private val directory: File, private val envelope: EncryptedEnvelope): DocumentAccess {
    private fun file(id: String): File { require(UUID.fromString(id).toString() == id); return File(directory,"$id.enc") }
    override suspend fun store(mimeType: String, input: InputStream): DocumentRef {
        require(mimeType in setOf("application/pdf","image/jpeg","image/png","image/webp","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        val id = UUID.randomUUID().toString(); envelope.write(file(id),envelope.bounded(input),"document:$id"); return DocumentRef(id)
    }
    override suspend fun read(ref: DocumentRef): InputStream = envelope.read(file(ref.id),"document:${ref.id}").inputStream()
}
/** Authenticated ledger backup primitive; caller validates and stages restoration. */
class LedgerBackup(private val envelope: EncryptedEnvelope) {
    fun save(file: File, state: LedgerState) = envelope.write(file, LedgerCodec.encode(state), "ledger-backup:v1")
    fun inspect(file: File): LedgerState = LedgerCodec.decode(envelope.read(file,"ledger-backup:v1"))
}
