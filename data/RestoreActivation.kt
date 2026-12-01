package au.org.claimly.data

/** Implementations must stage documents and metadata in an isolated generation,
 * then atomically publish the generation while all application writers are stopped.
 * Never implement publication as a series of independent live file replacements. */
interface RestoreTarget {
    fun stage(snapshot: FullSnapshot): StagedRestore
}
interface StagedRestore : AutoCloseable {
    /** On failure the old generation must remain active. */
    fun publish()
    /** Discard unpublished staging; must not delete an already published generation. */
    override fun close()
}
class RestoreActivation(private val target: RestoreTarget) {
    @Synchronized fun activate(backup: ByteArray, password: CharArray) {
        val snapshot = FullBackup.decode(backup, password)
        RestoreStore.validateLedger(snapshot.ledger)
        target.stage(snapshot).use { it.publish() }
    }
}
