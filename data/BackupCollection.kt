package au.org.claimly.data

import au.org.claimly.contracts.*
import java.io.*

/** Capture referenced originals and historical exports only. Caller must exclude concurrent writes. */
class BackupCollection(private val storage: DocumentAccess) {
    suspend fun collect(
        state: LedgerState,
        configuration: ByteArray,
        reminders: ByteArray,
        templates: Map<BatchKind, ByteArray> = emptyMap()
    ): FullSnapshot {
        RestoreStore.validateLedger(state)
        require(configuration.size <= 1024*1024 && reminders.size <= 1024*1024)
        val refs = (state.invoices.values.map { it.document } + state.exports.values.flatMap { it.workbooks + it.supportingPdfs }).distinct()
        require(refs.size <= 10000)
        val ledger = LedgerCodec.encode(state)
        val ledgerSize = ledger.size
        ledger.fill(0)
        require(templates.values.all { it.size in 1..FullBackup.TEMPLATE_LIMIT })
        var remaining = FullBackup.LIMIT.toLong() - ledgerSize - configuration.size - reminders.size -
            16 - FullBackup.templateCost(templates)
        require(remaining >= 0) { "Backup size limit exceeded" }
        val docs = linkedMapOf<String,ByteArray>()
        try {
            for (ref in refs) {
                remaining -= 42
                require(remaining > 0) { "Backup size limit exceeded" }
                val bytes = storage.read(ref).use { input ->
                    val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                    val max = minOf(remaining,32L*1024*1024)
                    while (true) {
                        val n = input.read(buffer); if (n < 0) break
                        require(n.toLong() <= max-out.size()) { "Backup size limit exceeded" }
                        out.write(buffer,0,n)
                    }
                    out.toByteArray()
                }
                require(bytes.isNotEmpty()); docs[ref.id] = bytes; remaining -= bytes.size
            }
            return FullSnapshot(state, docs, configuration.copyOf(), reminders.copyOf(), templates.mapValues { it.value.copyOf() })
        } catch (failure: Throwable) { docs.values.forEach { it.fill(0) }; throw failure }
    }
}
