package au.org.claimly.data

import au.org.claimly.contracts.*
import au.org.claimly.core.*
import au.org.claimly.export.*
import java.io.*

/** No default vehicle rate: user must explicitly configure it. */
data class PrivateSettings(val vehiclePercent: String? = null, val remindersEnabled: Boolean = false, val setupCompleted: Boolean = false, val appLockEnabled: Boolean = false) {
    init { vehiclePercent?.let { require(it.length <= 24); Finance.rate(it) } }
}
class PrivateConfiguration(private val directory: File, private val envelope: EncryptedEnvelope): ExportConfiguration {
    private val settingsFile = File(directory, "settings.enc")
    @Synchronized fun settings(): PrivateSettings {
        if (!settingsFile.exists()) return PrivateSettings()
        return DataInputStream(envelope.read(settingsFile,"settings:v1").inputStream()).use {
            val version = it.readInt(); require(version in 1..3)
            val result = PrivateSettings(if(it.readBoolean()) it.readUTF() else null,it.readBoolean(), if (version >= 2) it.readBoolean() else false, if (version >= 3) it.readBoolean() else false)
            require(it.read() == -1); result
        }
    }
    @Synchronized fun save(settings: PrivateSettings) {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { it.writeInt(3); it.writeBoolean(settings.vehiclePercent != null); settings.vehiclePercent?.let(it::writeUTF); it.writeBoolean(settings.remindersEnabled); it.writeBoolean(settings.setupCompleted); it.writeBoolean(settings.appLockEnabled) }
        envelope.write(settingsFile,bytes.toByteArray(),"settings:v1")
    }
    private fun file(kind: BatchKind) = File(directory,"template-${kind.name}.enc")
    private fun context(kind: BatchKind) = "template:v1:${kind.name}"
    fun hasTemplate(kind: BatchKind) = file(kind).isFile
    /** Explicit user approval required. Structural validation is not sanitisation. */
    @Synchronized fun importTemplate(kind: BatchKind, input: InputStream, approvedBlank: Boolean) {
        require(approvedBlank) { "Confirm this is an approved blank template" }
        val bytes = input.use { envelope.bounded(it, 8 * 1024 * 1024) }
        XlsxWriter.write(bytes.inputStream(),kind,WorkbookPlan(emptyMap(),emptyList(),Finance.totals(emptyList())))
        envelope.write(file(kind),bytes,context(kind))
    }
    override suspend fun template(kind: BatchKind): InputStream = envelope.read(file(kind),context(kind)).inputStream()
    override suspend fun headers(batch: Batch): Map<String,CellValue> = emptyMap()
}
