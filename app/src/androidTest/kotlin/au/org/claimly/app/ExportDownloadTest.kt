package au.org.claimly.app

import au.org.claimly.contracts.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class ExportDownloadTest {
    private val result = ExportResult(listOf(DocumentRef("book1"), DocumentRef("book2")),
        listOf(DocumentRef("pdf1"), DocumentRef("pdf2")))
    private val files = mapOf("book1" to "workbook one", "book2" to "workbook two",
        "pdf1" to "supporting one", "pdf2" to "supporting two")
    private val storage = object : DocumentAccess {
        override suspend fun read(ref: DocumentRef): InputStream =
            ByteArrayInputStream(files.getValue(ref.id).encodeToByteArray())
        override suspend fun store(mimeType: String, input: InputStream): DocumentRef =
            error("Downloads must not modify storage")
    }
    private val writer = ExportDownload(storage) { it == result }

    @Test fun individualDownloadsPreserveBytes() = runBlocking {
        for ((kind, expected) in listOf(ExportDownload.Kind.WORKBOOK to "workbook two",
            ExportDownload.Kind.SUPPORTING_PDF to "supporting two")) {
            val out = ByteArrayOutputStream()
            writer.write(result, kind, 1, out)
            assertArrayEquals(expected.encodeToByteArray(), out.toByteArray())
        }
    }

    @Test fun archiveIncludesEveryRecordedFile() = runBlocking {
        val out = ByteArrayOutputStream()
        writer.write(result, ExportDownload.Kind.ZIP, 0, out)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                assertFalse(entries.containsKey(entry.name))
                entries[entry.name] = zip.readBytes().decodeToString()
                zip.closeEntry()
            }
        }
        assertEquals(mapOf("Claim-1.xlsx" to "workbook one", "Claim-2.xlsx" to "workbook two",
            "Supporting-1.pdf" to "supporting one", "Supporting-2.pdf" to "supporting two"), entries)
    }

    @Test fun unrecordedExportsAreRejectedBeforeWriting() = runBlocking {
        val out = ByteArrayOutputStream()
        val rejected = runCatching {
            writer.write(result.copy(workbooks = listOf(DocumentRef("private"))),
                ExportDownload.Kind.ZIP, 0, out)
        }
        assertTrue(rejected.exceptionOrNull() is IllegalArgumentException)
        assertEquals(0, out.size())
    }
}
