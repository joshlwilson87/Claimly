package au.org.claimly.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.PageRect
import au.org.claimly.contracts.SupportingEntry
import au.org.claimly.contracts.DocumentAccess
import au.org.claimly.contracts.DocumentRef
import au.org.claimly.data.EncryptedEnvelope
import au.org.claimly.documents.AndroidDocumentEngine
import au.org.claimly.documents.MlKitRecognizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec

class LongReceiptTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun encryptedDraftReopensReordersAndProducesReadablePdf() = runBlocking {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "section-test-").toFile()
        try {
            val envelope = EncryptedEnvelope(SecretKeySpec(ByteArray(32) { 9 }, "AES"))
            val draft = ReceiptCaptureDraft(directory, envelope)
            val top = section(directory, "top.jpg", listOf("DEMO STORE", "24/11/2026", "PAPER 10.00",
                "MILK 4.00", "COFFEE 6.00", "PENS 12.00"))
            val bottom = section(directory, "bottom.jpg", listOf("MILK 4.00", "COFFEE 6.00", "PENS 12.00",
                "DISCOUNT -2.00", "TOTAL 30.00", "GST 2.73"))
            val first = draft.capture(top, emptyList(), null)
            val all = draft.capture(bottom, first, null)
            val reopened = ReceiptCaptureDraft(directory, envelope)
            assertEquals(all, reopened.load())
            reopened.update(all.reversed())
            assertEquals(all.reversed(), reopened.load())
            reopened.update(all)
            assertEquals(all, reopened.load())

            val pdf = File(directory, "receipt.pdf")
            pdf.outputStream().use { reopened.pdf(all, it) }
            PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(2, renderer.pageCount)
            }
            val support = File(directory, "supporting.pdf")
            val access = object : DocumentAccess {
                override suspend fun read(ref: DocumentRef): InputStream = pdf.inputStream()
                override suspend fun store(mimeType: String, input: InputStream): DocumentRef {
                    assertEquals("application/pdf", mimeType)
                    support.outputStream().use { input.copyTo(it) }
                    return DocumentRef("support")
                }
            }
            MlKitRecognizer().use { recognizer ->
                val engine = AndroidDocumentEngine(access, directory, recognizer)
                val extraction = engine.extract(DocumentRef("synthetic"))
                assertTrue(extraction.totals.any { it.value == 3000L })
                assertTrue(extraction.taxes.any { it.value == 273L })
                assertEquals(1, extraction.items.count { it.description.contains("COFFEE", ignoreCase = true) })
                assertEquals(DocumentRef("support"), engine.compileSupportingPdf(listOf(
                    SupportingEntry(DocumentRef("synthetic"), "1", "Synthetic", 3000, 273,
                        listOf(PageRect(0, 0.0, 0.0, 1.0, 1.0)))
                )))
                PdfRenderer(ParcelFileDescriptor.open(support, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                    assertEquals(2, renderer.pageCount)
                    renderer.openPage(0).use { page ->
                        val sample = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(sample, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            assertEquals(Color.BLACK, sample.getPixel(297, 335))
                        } finally { sample.recycle() }
                    }
                }
            }
            assertEquals(first, reopened.remove(all, 1))
            assertEquals(first, reopened.load())
            reopened.clear()
            assertTrue(reopened.load().isEmpty())
        } finally { directory.deleteRecursively() }
    }

    private fun section(directory: File, name: String, lines: List<String>): File {
        val bitmap = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 54f }
            lines.forEachIndexed { index, line -> canvas.drawText(line, 65f, 135f + 175f * index, paint) }
            File(directory, name).also { file ->
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
            }
        } finally { bitmap.recycle() }
    }
}
