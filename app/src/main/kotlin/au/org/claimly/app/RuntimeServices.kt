package au.org.claimly.app

import android.content.Context
import android.system.Os
import android.system.OsConstants
import androidx.room.Room
import androidx.room.RoomDatabase
import au.org.claimly.contracts.BatchKind
import au.org.claimly.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

internal class StorageLocation(val root: File, val legacyDatabase: String, val envelope: EncryptedEnvelope) {
    val generations = GenerationRestore(File(root, "generations"), envelope)

    companion object {
        fun forApp(context: Context): StorageLocation {
            val root = File(context.noBackupFilesDir, "claimly")
            val legacy = context.getDatabasePath("claimly.db")
            val existing = root.walkTopDown().any { it.isFile } || legacy.exists()
            val envelope = EncryptedEnvelope(AndroidKeys.load("claimly-device-v1", !existing))
            return StorageLocation(root, legacy.absolutePath, envelope)
        }
    }
}

/** Gates calls for the active generation. A replaced session can never resume queued writes. */
class RuntimeServices private constructor(
    private val context: Context,
    private val location: StorageLocation,
    private val lock: Mutex,
    private val database: ClaimlyDatabase,
    val ledger: Ledger,
    val storage: EncryptedDocumentStore,
    val configuration: PrivateConfiguration,
    private val reminders: ReminderStore
) : AutoCloseable {
    private var active = true

    internal suspend fun <T> access(operation: suspend () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            check(active) { "Claimly storage session was replaced" }
            operation()
        }
    }

    internal suspend fun writeBackup(password: CharArray, output: () -> OutputStream) = access {
        val templates = mutableMapOf<BatchKind, ByteArray>()
        val settings = PrivateConfiguration.encodeSettings(configuration.settings())
        val reminderBytes = ReminderStore.encode(reminders.read())
        try {
            for (kind in BatchKind.entries) {
                if (configuration.hasTemplate(kind)) templates[kind] = configuration.readTemplate(kind)
            }
            val snapshot = BackupCollection(storage).collect(ledger.snapshot(), settings, reminderBytes, templates)
            val encrypted = try { FullBackup.encode(snapshot, password) } finally { snapshot.clearPayloads() }
            coroutineContext.ensureActive()
            output().use { it.write(encrypted) }
        } finally {
            settings.fill(0)
            reminderBytes.fill(0)
            templates.values.forEach { it.fill(0) }
        }
    }

    internal suspend fun restore(
        password: CharArray,
        input: () -> InputStream,
        checkSettings: (PrivateSettings) -> Unit,
        prepareRuntime: (RuntimeServices) -> Unit,
        activate: (RuntimeServices) -> Unit
    ) = access {
        val archive = input().use { location.envelope.bounded(it, FullBackup.MAX_ARCHIVE_BYTES) }
        val snapshot = FullBackup.decode(archive, password)
        val staged = try {
            RestoreStore.validateLedger(snapshot.ledger)
            val settings = PrivateConfiguration.decodeSettings(snapshot.settings)
            checkSettings(settings)
            val reminderRows = if (snapshot.reminders.isEmpty()) emptyList() else ReminderStore.decode(snapshot.reminders)
            location.generations.stage { dir ->
                val configDir = File(dir, "configuration")
                val config = PrivateConfiguration(configDir, location.envelope)
                config.save(settings)
                snapshot.templates.forEach { (kind, bytes) -> config.importTemplate(kind, bytes.inputStream(), true) }
                ReminderStore(File(configDir, "reminders.enc"), location.envelope).update { reminderRows }
                snapshot.documents.forEach { (id, bytes) ->
                    location.envelope.write(File(dir, "documents/$id.enc"), bytes, "document:$id")
                }
                val db = openDatabase(context, File(dir, "claimly.db").absolutePath, staging = true)
                try {
                    RoomLedger(db, location.envelope).update { snapshot.ledger }
                } finally {
                    db.close()
                }
            }
        } finally {
            snapshot.clearPayloads()
        }
        staged.use {
            val replacement = openAt(context, location, staged.directory, lock)
            try {
                prepareRuntime(replacement)
                // Make staged directory entries durable before the pointer can refer to them.
                staged.directory.walkBottomUp().filter(File::isDirectory).forEach(::syncDirectory)
                syncDirectory(checkNotNull(staged.directory.parentFile))
                syncDirectory(location.root)
                syncDirectory(checkNotNull(location.root.parentFile))
                coroutineContext.ensureActive()
                staged.publish()
            } catch (failure: Throwable) {
                replacement.close()
                throw failure
            }

            // No suspension between publication and the in-process handoff.
            active = false
            runCatching { syncDirectory(checkNotNull(staged.directory.parentFile)) }
            try {
                activate(replacement)
            } finally {
                runCatching { close() }
            }
        }
    }

    private fun syncDirectory(directory: File) {
        val descriptor = Os.open(directory.absolutePath, OsConstants.O_RDONLY or OsConstants.O_DIRECTORY, 0)
        try { Os.fsync(descriptor) } finally { Os.close(descriptor) }
    }

    override fun close() {
        active = false
        database.close()
    }

    companion object {
        fun open(context: Context): RuntimeServices = open(context, StorageLocation.forApp(context))

        internal fun open(context: Context, location: StorageLocation): RuntimeServices =
            openAt(context, location, location.generations.active(), Mutex())

        private fun openDatabase(context: Context, name: String, staging: Boolean = false): ClaimlyDatabase {
            val builder = Room.databaseBuilder(context.applicationContext, ClaimlyDatabase::class.java, name)
            if (staging) builder.setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            return builder.build()
        }

        private fun openAt(context: Context, location: StorageLocation, directory: File?, lock: Mutex): RuntimeServices {
            val data = directory ?: location.root
            val app = context.applicationContext
            val dbName = directory?.let { File(it, "claimly.db").absolutePath } ?: location.legacyDatabase
            // A selected generation must already be complete. Avoid creating an empty ledger after corruption.
            if (directory != null) check(File(dbName).isFile && File(data, "configuration/settings.enc").isFile)
            val database = openDatabase(app, dbName)
            try {
                val ledger = Ledger(RoomLedger(database, location.envelope))
                ledger.snapshot()
                val configDir = File(data, "configuration")
                val configuration = PrivateConfiguration(configDir, location.envelope)
                configuration.settings()
                return RuntimeServices(
                    app, location, lock, database, ledger,
                    EncryptedDocumentStore(File(data, "documents"), location.envelope), configuration,
                    ReminderStore(File(configDir, "reminders.enc"), location.envelope)
                )
            } catch (failure: Throwable) {
                database.close()
                throw failure
            }
        }
    }
}
