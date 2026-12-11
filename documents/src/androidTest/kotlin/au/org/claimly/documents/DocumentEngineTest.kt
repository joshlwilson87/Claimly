package au.org.claimly.documents

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import au.org.claimly.contracts.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import org.junit.Test
import org.junit.Assert.*
import java.io.*

class DocumentEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val cache = instrumentation.targetContext.cacheDir
    private class Access(private val assets: android.content.res.AssetManager): DocumentAccess {
        val stored = mutableListOf<ByteArray>()
        val synthetic = mutableMapOf<String, ByteArray>()
        override suspend fun read(ref: DocumentRef): InputStream = synthetic[ref.id]?.inputStream() ?: assets.open(ref.id)
        override suspend fun store(mimeType: String, input: InputStream): DocumentRef {
            assertEquals("application/pdf", mimeType)
            stored.add(input.readBytes())
            return DocumentRef("export-${stored.size}")
        }
    }
    private val access = Access(instrumentation.context.assets)
    private val engine = AndroidDocumentEngine(access, cache, object: LocalTextRecognizer {
        override suspend fun recognize(bitmap: android.graphics.Bitmap, page: Int) = emptyList<ReceiptLine>()
    })
    private fun entry(name: String, masks: List<PageRect> = emptyList()) = SupportingEntry(DocumentRef(name), "TEST", "Synthetic", 1000, 100, masks)
    private fun mask(page: Int) = PageRect(page, 0.0, 0.0, 1.0, 1.0)
    private fun nearest(pixel: Int): Char = mapOf('R' to Color.RED, 'G' to Color.GREEN, 'B' to Color.BLUE, 'Y' to Color.YELLOW).minByOrNull { (_, c) ->
        listOf(Color.red(pixel)-Color.red(c), Color.green(pixel)-Color.green(c), Color.blue(pixel)-Color.blue(c)).sumOf { it*it }
    }!!.key
    @Test fun allExifOrientations() = runBlocking {
        val expected = listOf("RGBY", "GRYB", "YBGR", "BYRG", "RBGY", "BRYG", "YGBR", "GYRB")
        for (i in 1..8) {
            val bytes = engine.preview(DocumentRef("orientation-$i.jpg"), 0, emptyList())
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
            try {
                val x=b.width/10; val y=b.height/10
                val corners=listOf(b.getPixel(x,y), b.getPixel(b.width-1-x,y), b.getPixel(x,b.height-1-y), b.getPixel(b.width-1-x,b.height-1-y))
                assertEquals("EXIF $i", expected[i-1], corners.map(::nearest).joinToString(""))
            } finally { b.recycle() }
        }
    }
    @Test fun opaquePreviewMask() = runBlocking {
        val bytes=engine.preview(DocumentRef("receipt.png"),0,listOf(mask(0)))
        val b=BitmapFactory.decodeByteArray(bytes,0,bytes.size)!!
        try { val row=IntArray(b.width); for(y in 0 until b.height) { b.getPixels(row,0,b.width,0,y,b.width,1); assertTrue(row.all { it==Color.BLACK }) } } finally { b.recycle() }
    }
    @Test fun partialPreviewPreservesUnmaskedPixels() = runBlocking {
        val ref=DocumentRef("receipt.png")
        val masks=listOf(PageRect(0,.113,.217,.519,.673), PageRect(0,.42,.51,.81,.91))
        val original=engine.preview(ref,0,emptyList())
        val masked=engine.preview(ref,0,masks)
        val a=BitmapFactory.decodeByteArray(original,0,original.size)!!
        val b=BitmapFactory.decodeByteArray(masked,0,masked.size)!!
        try {
            assertEquals(a.width,b.width); assertEquals(a.height,b.height)
            val regions=masks.map { it.pixelMask(a.width,a.height) }
            val ar=IntArray(a.width); val br=IntArray(a.width)
            for(y in 0 until a.height) {
                a.getPixels(ar,0,a.width,0,y,a.width,1)
                b.getPixels(br,0,b.width,0,y,b.width,1)
                for(x in ar.indices) {
                    val hidden=regions.any { x>=it.left && x<it.right && y>=it.top && y<it.bottom }
                    assertEquals(if(hidden) Color.BLACK else ar[x],br[x])
                }
            }
            assertArrayEquals(original,engine.preview(ref,0,emptyList()))
        } finally { a.recycle(); b.recycle() }
    }
    @Test fun redactedMultipageExport() = runBlocking {
        engine.compileSupportingPdf(listOf(entry("two-pages.pdf",listOf(mask(0),mask(1)))))
        val bytes=access.stored.single()
        val file=File.createTempFile("claimly-test-", ".pdf",cache)
        try {
            file.writeBytes(bytes)
            PdfRenderer(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(2,renderer.pageCount)
                for(i in 0..1) renderer.openPage(i).use { page ->
                    val b=android.graphics.Bitmap.createBitmap(595,842,android.graphics.Bitmap.Config.ARGB_8888)
                    try { b.eraseColor(Color.WHITE); page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT); assertEquals(Color.BLACK,b.getPixel(297,150)) } finally { b.recycle() }
                }
            }
        } finally { file.delete() }
    }
    @Test fun photographicLongReceiptsProduceEmailSizedExport() = runBlocking {
        val bitmap = android.graphics.Bitmap.createBitmap(1500, 2000, android.graphics.Bitmap.Config.ARGB_8888)
        val jpeg = try {
            val random = java.util.Random(123)
            val row = IntArray(bitmap.width)
            for (y in 0 until bitmap.height) {
                for (x in row.indices) {
                    val tone = 190 + random.nextInt(66)
                    row[x] = Color.rgb(tone, tone, tone)
                }
                bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
            }
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; textSize = 30f
            }
            for (y in 80..1900 step 65) canvas.drawText("SYNTHETIC RECEIPT  ITEM  12.34", 100f, y.toFloat(), paint)
            ByteArrayOutputStream().also { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it)) }.toByteArray()
        } finally { bitmap.recycle() }
        val sections = ByteArrayOutputStream().also { output ->
            val writer = SectionPdf(output)
            repeat(5) { writer.page(jpeg, 1500, 2000, 1) }
            writer.finish()
        }.toByteArray()
        access.synthetic["long-a.pdf"] = sections
        access.synthetic["long-b.pdf"] = sections
        engine.compileSupportingPdf(listOf(
            entry("long-a.pdf").copy(reference = "A"),
            entry("long-b.pdf").copy(reference = "B"),
            entry("two-pages.pdf").copy(reference = "C")
        ))
        val bytes = access.stored.single()
        assertTrue("Expected email-sized PDF, got ${bytes.size} bytes", bytes.size < 8 * 1024 * 1024)
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("/Filter /DCTDecode"))
        val file = File.createTempFile("claimly-compact-", ".pdf", cache)
        try {
            file.writeBytes(bytes)
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(12, renderer.pageCount)
                for (index in 0 until renderer.pageCount) renderer.openPage(index).use { page ->
                    val rendered = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        rendered.eraseColor(Color.WHITE)
                        page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        assertTrue((100..700 step 3).any { y ->
                            (50..545 step 3).any { x -> Color.red(rendered.getPixel(x, y)) < 100 }
                        })
                    } finally { rendered.recycle() }
                }
            }
        } finally { file.delete() }
        assertArrayEquals(sections, access.synthetic.getValue("long-a.pdf"))
        assertArrayEquals(sections, access.synthetic.getValue("long-b.pdf"))
    }

    @Test fun malformedExportsNeverStored() = runBlocking {
        for(name in listOf("broken.pdf","broken.png")) {
            val result=runCatching { engine.compileSupportingPdf(listOf(entry(name))) }
            assertTrue(name,result.isFailure)
            assertTrue(access.stored.isEmpty())
        }
    }
    @Test fun invalidPageMaskNeverStored() = runBlocking {
        assertTrue(runCatching { engine.compileSupportingPdf(listOf(entry("receipt.png",listOf(mask(1))))) }.isFailure)
        assertTrue(access.stored.isEmpty())
    }
    @Test fun cancellationDuringRecognitionReleasesBitmapAndScratch() = runBlocking {
        val privateCache = File.createTempFile("cancel-test-", ".dir", cache).apply { check(delete()); check(mkdir()) }
        val entered = kotlinx.coroutines.CompletableDeferred<android.graphics.Bitmap>()
        val cancellable = AndroidDocumentEngine(access, privateCache, object: LocalTextRecognizer {
            override suspend fun recognize(bitmap: android.graphics.Bitmap, page: Int): List<ReceiptLine> {
                entered.complete(bitmap)
                kotlinx.coroutines.awaitCancellation()
            }
        })
        try {
            kotlinx.coroutines.coroutineScope {
                val job = launch { cancellable.extract(DocumentRef("receipt.png")) }
                try {
                    val bitmap = kotlinx.coroutines.withTimeout(10000) { entered.await() }
                    job.cancelAndJoin()
                    assertTrue(bitmap.isRecycled)
                    assertTrue(File(privateCache, "claimly-document-scratch-v1").listFiles()!!.isEmpty())
                    assertTrue(access.stored.isEmpty())
                    // A subsequent operation must acquire the same process-wide lock.
                    kotlinx.coroutines.withTimeout(10000) {
                        assertTrue(cancellable.preview(DocumentRef("receipt.png"), 0, emptyList()).isNotEmpty())
                    }
                } finally { job.cancelAndJoin() }
            }
        } finally { privateCache.deleteRecursively() }
    }
}
