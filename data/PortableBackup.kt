package au.org.claimly.data

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Password-protected ledger envelope. Version 1 fixes KDF parameters. */
object PortableBackup {
    private const val rounds = 600_000
    private const val limit = 32 * 1024 * 1024
    private val magic = byteArrayOf(67,76,66,1)
    private fun envelope(password: CharArray, salt: ByteArray): EncryptedEnvelope {
        require(password.size in 12..1024) { "Password must contain at least 12 characters" }
        val spec = PBEKeySpec(password, salt, rounds, 256)
        val raw = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        return try { EncryptedEnvelope(SecretKeySpec(raw,"AES"),limit) } finally { raw.fill(0) }
    }
    fun encode(state: LedgerState, password: CharArray): ByteArray {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val plain = LedgerCodec.encode(state)
        return try { magic + salt + envelope(password,salt).seal(plain,"portable-ledger:v1") } finally { plain.fill(0) }
    }
    fun decode(bytes: ByteArray, password: CharArray): LedgerState {
        require(bytes.size in 49..(limit+49) && bytes.copyOfRange(0,4).contentEquals(magic))
        val plain = envelope(password,bytes.copyOfRange(4,20)).open(bytes.copyOfRange(20,bytes.size),"portable-ledger:v1")
        return try { LedgerCodec.decode(plain) } finally { plain.fill(0) }
    }
}
