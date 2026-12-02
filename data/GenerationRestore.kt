package au.org.claimly.data

import java.io.File
import java.util.UUID

/** Offline generation staging. Host must stop all writers and reopen storage after publish.
 * The active pointer is authenticated; old generations are retained for recovery. */
class GenerationRestore(private val root: File, private val crypto: EncryptedEnvelope): RestoreTarget {
    private val pointer = File(root, "active.enc")
    fun active(): File? {
        if (!pointer.exists()) return null
        val id = crypto.read(pointer, "generation-pointer:v1").toString(Charsets.UTF_8)
        require(UUID.fromString(id).toString() == id)
        return File(root,id).also { require(it.isDirectory) }
    }
    override fun stage(snapshot: FullSnapshot): StagedRestore {
        RestoreStore.validateLedger(snapshot.ledger)
        return stage { dir ->
            crypto.write(File(dir,"ledger.enc"),LedgerCodec.encode(snapshot.ledger),"generation:${dir.name}:ledger")
            crypto.write(File(dir,"settings.enc"),snapshot.settings,"generation:${dir.name}:settings")
            crypto.write(File(dir,"reminders.enc"),snapshot.reminders,"generation:${dir.name}:reminders")
            snapshot.documents.forEach { (doc,bytes) ->
                require(UUID.fromString(doc).toString()==doc)
                crypto.write(File(dir,"documents/$doc.enc"),bytes,"document:$doc")
            }
        }
    }

    internal interface StagedGeneration : StagedRestore { val directory: File }

    internal fun stage(prepare: (File) -> Unit): StagedGeneration {
        require(root.isDirectory || root.mkdirs())
        val id = UUID.randomUUID().toString()
        val dir = File(root,id)
        check(dir.mkdir())
        try {
            prepare(dir)
        } catch (failure: Throwable) {
            dir.deleteRecursively()
            throw failure
        }
        return object : StagedGeneration {
            override val directory = dir
            private var published=false
            private var closed=false
            override fun publish() {
                check(!closed && !published)
                crypto.write(pointer,id.toByteArray(Charsets.UTF_8),"generation-pointer:v1")
                published=true
            }
            override fun close() { if (!closed && !published) dir.deleteRecursively(); closed=true }
        }
    }
    fun readLedger(dir: File): LedgerState = LedgerCodec.decode(crypto.read(File(dir,"ledger.enc"),"generation:${dir.name}:ledger"))
}
