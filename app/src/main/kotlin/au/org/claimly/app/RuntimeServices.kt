package au.org.claimly.app

import android.content.Context
import androidx.room.Room
import au.org.claimly.data.*
import java.io.File

/** Open on IO dispatcher. Application owner retains one instance until shutdown. */
class RuntimeServices private constructor(val database: ClaimlyDatabase, val ledger: Ledger,
    val storage: EncryptedDocumentStore, val configuration: PrivateConfiguration): AutoCloseable {
    override fun close() = database.close()
    companion object {
        @Synchronized fun open(context: Context): RuntimeServices {
            val app = context.applicationContext
            val root = File(app.noBackupFilesDir,"claimly")
            val dbName = "claimly.db"
            val existing = root.walkTopDown().any { it.isFile } || app.getDatabasePath(dbName).exists()
            val envelope = EncryptedEnvelope(AndroidKeys.load("claimly-device-v1", !existing))
            val database = Room.databaseBuilder(app,ClaimlyDatabase::class.java,dbName).build()
            try {
                val ledger = Ledger(RoomLedger(database,envelope))
                ledger.snapshot() // Fail closed before presenting UI if key or ledger is invalid.
                val configuration = PrivateConfiguration(File(root,"configuration"),envelope)
                configuration.settings()
                return RuntimeServices(database,ledger,EncryptedDocumentStore(File(root,"documents"),envelope),configuration)
            } catch (failure: Throwable) { database.close(); throw failure }
        }
    }
}
