package au.org.claimly.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.*
import au.org.claimly.core.ClaimService
import au.org.claimly.core.ExpenseReminder
import au.org.claimly.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import java.time.LocalDate
import java.util.UUID

class BackupRestoreTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val password = "synthetic backup password".toCharArray()

    @Test fun restoresSyntheticDataAcrossDeviceKeysAndReopen() = runBlocking(Dispatchers.IO) {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "backup-test-").toFile()
        val aliases = listOf("claimly-test-${UUID.randomUUID()}", "claimly-test-${UUID.randomUUID()}")
        val sessions = mutableListOf<RuntimeServices>()
        try {
            fun location(name: String, alias: String): StorageLocation {
                val root = File(directory, name).apply { check(mkdir()) }
                val envelope = EncryptedEnvelope(AndroidKeys.load(alias, true))
                return StorageLocation(root, File(root, "legacy.db").absolutePath, envelope)
            }
            val origin = location("origin", aliases[0])
            val destination = location("destination", aliases[1])
            val source = RuntimeServices.open(context, origin).also(sessions::add)
            val target = RuntimeServices.open(context, destination).also(sessions::add)
            val mdbaTemplate = asset("blank-mdba.xlsx")
            val expenseTemplate = asset("blank-expense.xlsx")
            val originalPdf = asset("two-pages.pdf")
            val settings = PrivateSettings("57.25", remindersEnabled = true, setupCompleted = true)
            val reminder = ExpenseReminder("synthetic-reminder", "Renewal", LocalDate.of(2026, 1, 8), 12, true, null)

            source.access {
                configuration(source, settings, mdbaTemplate, expenseTemplate)
                val ref = source.storage.store("application/pdf", originalPdf.inputStream())
                val invoice = Invoice("receipt", ref, "Synthetic supplier", "2026-01-08", 2200, 200,
                    ReceiptDetails("51824753556", "SYNTHETIC-1", 2200, "eftpos"))
                source.ledger.saveReviewedInvoice(invoice, listOf(
                    InvoiceItem(invoice.id, "line-a", 1100, 100, "Synthetic expense", "2", "5.50"),
                    InvoiceItem(invoice.id, "line-b", 660, 60, "Synthetic reimbursement")
                ))
                source.ledger.addAccount("Synthetic account")
                val claim = source.ledger.createBatch(BatchKind.MDBA)
                source.ledger.saveExpense(claim.id, Expense("expense", invoice.id, ClaimKind.EMPLOYMENT,
                    invoice.date, "Synthetic expense", 1100, 100, null, null,
                    allocations = listOf(Allocation("line-a", 1100, 100))))
                val draft = source.ledger.createBatch(BatchKind.REIMBURSEMENT)
                source.ledger.saveExpense(draft.id, Expense("reimbursement", invoice.id, ClaimKind.REIMBURSEMENT,
                    invoice.date, "Synthetic reimbursement", 660, 60, "Synthetic account", null))
                ReminderStore(File(origin.root, "configuration/reminders.enc"), origin.envelope).update { listOf(reminder) }
                DocumentRuntime(context, source).use { documents ->
                    val actions = ClaimService(source.ledger, source.storage, documents.engine, source.configuration)
                    actions.export(claim.id)
                }
            }
            val expected = source.access { source.ledger.snapshot() }
            val archive = ByteArrayOutputStream().let { output ->
                source.writeBackup(password) { output }
                output.toByteArray()
            }
            val expectedDocuments = source.access {
                (expected.invoices.values.map { it.document } +
                    expected.exports.values.flatMap { it.workbooks + it.supportingPdfs })
                    .associateWith { ref -> source.storage.read(ref).use { it.readBytes() } }
            }

            val oldDraft = target.access {
                target.configuration.save(PrivateSettings("12"))
                target.ledger.createBatch(BatchKind.REIMBURSEMENT)
            }
            val damaged = archive.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            var active: RuntimeServices? = null
            suspend fun restore(bytes: ByteArray, key: CharArray = password, failBeforePublication: Boolean = false) {
                target.restore(
                    key, { bytes.inputStream() }, checkSettings = {},
                    prepareRuntime = { if (failBeforePublication) error("Synthetic preparation failure") },
                    activate = { active = it; sessions.add(it) }
                )
            }
            suspend fun assertPreviousGeneration() {
                assertNull(active)
                assertNull(destination.generations.active())
                assertEquals(oldDraft, target.access { target.ledger.snapshot().batches.getValue(oldDraft.id) })
                assertEquals("12", target.access { target.configuration.settings().vehiclePercent })
                assertEquals(0, File(destination.root, "generations").listFiles().orEmpty().size)
            }

            assertTrue(runCatching { restore(archive, "incorrect-password".toCharArray()) }.isFailure)
            assertPreviousGeneration()
            assertTrue(runCatching { restore(damaged) }.isFailure)
            assertPreviousGeneration()
            assertTrue(runCatching { restore(archive.copyOf(archive.size / 2)) }.isFailure)
            assertPreviousGeneration()
            val invalidTemplate = FullBackup.decode(archive, password).let { snapshot ->
                try { FullBackup.encode(snapshot.copy(templates = mapOf(BatchKind.MDBA to byteArrayOf(0))), password) }
                finally { snapshot.clearPayloads() }
            }
            assertTrue(runCatching { restore(invalidTemplate) }.isFailure)
            assertPreviousGeneration()
            assertTrue(runCatching { restore(archive, failBeforePublication = true) }.isFailure)
            assertPreviousGeneration()

            restore(archive)
            val restored = requireNotNull(active)
            assertTrue(runCatching { target.access { target.ledger.createBatch(BatchKind.MDBA) } }.isFailure)
            assertTrue(File(destination.root, "legacy.db").isFile)
            val activeDirectory = requireNotNull(destination.generations.active())
            assertEquals(listOf(reminder), ReminderStore(File(activeDirectory, "configuration/reminders.enc"), destination.envelope).read())
            restored.use {
                restored.access {
                    assertEquals(expected, restored.ledger.snapshot())
                    assertEquals(settings, restored.configuration.settings())
                    assertArrayEquals(mdbaTemplate, restored.configuration.template(BatchKind.MDBA).use { it.readBytes() })
                    assertArrayEquals(expenseTemplate, restored.configuration.template(BatchKind.REIMBURSEMENT).use { it.readBytes() })
                    expectedDocuments.forEach { (ref, bytes) ->
                        assertArrayEquals(bytes, restored.storage.read(ref).use { it.readBytes() })
                    }
                }
            }
            sessions.remove(restored)
            RuntimeServices.open(context, destination).use { reopened ->
                reopened.access {
                    assertEquals(expected, reopened.ledger.snapshot())
                    reopened.ledger.createBatch(BatchKind.MDBA)
                }
            }
            RuntimeServices.open(context, destination).use { reopened ->
                assertEquals(expected.batches.size + 1, reopened.access { reopened.ledger.snapshot().batches.size })
            }
        } finally {
            password.fill('\u0000')
            sessions.asReversed().forEach { runCatching { it.close() } }
            directory.deleteRecursively()
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            aliases.forEach(store::deleteEntry)
        }
    }

    private fun configuration(services: RuntimeServices, settings: PrivateSettings, mdba: ByteArray, expense: ByteArray) {
        services.configuration.save(settings)
        services.configuration.importTemplate(BatchKind.MDBA, mdba.inputStream(), true)
        services.configuration.importTemplate(BatchKind.REIMBURSEMENT, expense.inputStream(), true)
    }

    private fun asset(name: String): ByteArray = instrumentation.context.assets.open(name).use { it.readBytes() }
}
