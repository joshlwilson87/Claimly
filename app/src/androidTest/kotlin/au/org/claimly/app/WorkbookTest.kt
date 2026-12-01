package au.org.claimly.app

import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.Batch
import au.org.claimly.contracts.BatchKind
import au.org.claimly.contracts.BatchState
import au.org.claimly.contracts.ClaimKind
import au.org.claimly.contracts.Expense
import au.org.claimly.data.EncryptedEnvelope
import au.org.claimly.data.PrivateConfiguration
import au.org.claimly.export.ExportPlanner
import au.org.claimly.export.XlsxWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkbookTest {
    @Test fun importsBlankTemplateAndExportsSyntheticExpense() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "workbook-test")
        try {
            val envelope = EncryptedEnvelope(SecretKeySpec(ByteArray(32), "AES"))
            val configuration = PrivateConfiguration(directory, envelope)
            val kind = BatchKind.MDBA
            val template = instrumentation.context.assets.open("blank-mdba.xlsx").use { it.readBytes() }
            configuration.importTemplate(kind, ByteArrayInputStream(template), true)
            assertTrue(PrivateConfiguration(directory, envelope).hasTemplate(kind))

            val expense = Expense("expense", "invoice", ClaimKind.EMPLOYMENT, "2026-11-01",
                "Synthetic receipt", 1100, 100, null, null)
            val plan = ExportPlanner.plan(Batch("batch", kind, BatchState.DRAFT, listOf(expense))).single()
            val workbook = XlsxWriter.write(ByteArrayInputStream(template), kind, plan)
            ZipInputStream(ByteArrayInputStream(workbook)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && entry.name != "xl/worksheets/sheet1.xml") entry = zip.nextEntry
                checkNotNull(entry)
                assertTrue(zip.readBytes().decodeToString().contains("Synthetic receipt"))
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
