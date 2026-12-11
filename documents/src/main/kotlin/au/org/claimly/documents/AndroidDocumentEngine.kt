package au.org.claimly.documents

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import au.org.claimly.contracts.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext
import java.io.*
import kotlin.math.*

/** Implementations must return displayed-page normalized geometry. */
interface LocalTextRecognizer { suspend fun recognize(bitmap: Bitmap, page: Int): List<ReceiptLine> }
class AndroidDocumentEngine(private val access: DocumentAccess, private val cache: File, private val recognizer: LocalTextRecognizer, private val embedded: EmbeddedTextRecognizer? = null): DocumentEngine {
    private val scratch = TemporaryDocuments(cache.absoluteFile)
    // Shared across engine instances in this process.
    private companion object { val operationLock = Mutex() }
    private suspend fun <T> operation(block: suspend () -> T): T = withContext(Dispatchers.IO) { operationLock.withLock { block() } }
    private suspend fun <T> source(ref: DocumentRef, block: suspend (File)->T): T {
        val f=scratch.create(false)
        try { access.read(ref).use { input -> f.outputStream().use { out ->
            val buffer=ByteArray(65536); var size=0L
            while(true) { coroutineContext.ensureActive(); val n=input.read(buffer); if(n<0) break; if(n==0) throw IOException("Document stream made no progress"); size+=n; require(size<=100L*1024*1024) { "Document exceeds 100 MiB" }; out.write(buffer,0,n) }
        } }; return block(f) } finally { f.delete() }
    }
    private fun isPdf(f: File)=f.inputStream().use { val b=ByteArray(5); it.read(b)==5 && String(b,Charsets.US_ASCII)=="%PDF-" }
    private suspend fun pages(f: File, selected: Int?=null, masks: List<PageRect> = emptyList(), ocr: Boolean = false, consume: suspend (Int,Bitmap)->Unit) {
        fun validate(count:Int) { require(count in 1..200); require(selected==null || selected in 0 until count); require(masks.all { it.page in 0 until count }) }
        suspend fun deliver(i:Int,b:Bitmap) { try { coroutineContext.ensureActive(); val c=Canvas(b); val p=Paint().apply { color=Color.BLACK; isAntiAlias=false }; masks.filter { it.page==i }.forEach { r -> val q=r.pixelMask(b.width,b.height); c.drawRect(q.left.toFloat(),q.top.toFloat(),q.right.toFloat(),q.bottom.toFloat(),p) }; consume(i,b) } finally { b.recycle() } }
        if(isPdf(f)) {
            val fd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try { PdfRenderer(fd) } catch(e:Throwable) { fd.close(); throw e }
            renderer.use { r -> validate(r.pageCount); for(i in 0 until r.pageCount) { if(selected!=null && selected!=i) continue; coroutineContext.ensureActive(); r.openPage(i).use { p ->
                val (width,height)=RenderSizing.pdf(p.width,p.height,ocr); val b=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                try { b.eraseColor(Color.WHITE); p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT) } catch(e:Throwable) { b.recycle(); throw e }; deliver(i,b)
            } } }
        } else {
            validate(1); coroutineContext.ensureActive(); val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }; BitmapFactory.decodeFile(f.path,bounds); require(bounds.outWidth>0 && bounds.outHeight>0) { "Unsupported image" }
            require(bounds.outMimeType in setOf("image/jpeg","image/png")) { "Only JPEG and PNG images supported" }
            val sample=RenderSizing.imageSample(bounds.outWidth,bounds.outHeight,ocr)
            val raw=BitmapFactory.decodeFile(f.path,BitmapFactory.Options().apply { inSampleSize=sample; inPreferredConfig=Bitmap.Config.ARGB_8888 }) ?: error("Invalid image")
            val b=try { val ex=ExifInterface(f); val m=Matrix(); if(ex.isFlipped) m.postScale(-1f,1f); m.postRotate(ex.rotationDegrees.toFloat()); val oriented=Bitmap.createBitmap(raw,0,0,raw.width,raw.height,m,true); try { Bitmap.createBitmap(oriented.width,oriented.height,Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(oriented,0f,0f,null) } } } finally { if(oriented!==raw) oriented.recycle() } } finally { raw.recycle() }; deliver(0,b)
        }
    }
    // Region decoding preserves source detail for upright long JPEG/PNG receipts.
    // Rotated or mirrored originals use the established oriented bitmap path.
    private suspend fun recognizeRegions(f:File):List<ReceiptLine>? {
        if(isPdf(f)) return null
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(f.path,bounds)
        if(bounds.outMimeType !in setOf("image/jpeg","image/png")) return null
        val tiles=RegionOcrPlan.plan(bounds.outWidth,bounds.outHeight)
        if(tiles.isEmpty()) return null
        val ex=ExifInterface(f)
        if(ex.isFlipped || ex.rotationDegrees!=0) return null
        @Suppress("DEPRECATION")
        val decoder=try { BitmapRegionDecoder.newInstance(f.path,false) } catch(e:IOException) { return null } catch(e:IllegalArgumentException) { return null }
        if(decoder==null) return null
        try {
            if(decoder.width!=bounds.outWidth || decoder.height!=bounds.outHeight) return null
            val lines=mutableListOf<ReceiptLine>()
            for(tile in tiles) {
                coroutineContext.ensureActive()
                val bitmap=try { decoder.decodeRegion(Rect(0,tile.top,bounds.outWidth,tile.bottom),BitmapFactory.Options().apply { inPreferredConfig=Bitmap.Config.ARGB_8888 }) } catch(e:IllegalArgumentException) { return null } ?: return null
                try {
                    // Match whole-image OCR: composite transparent pixels against white.
                    val opaque=if(bitmap.hasAlpha()) Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888) else bitmap
                    val recognized=try {
                        if(opaque!==bitmap) Canvas(opaque).apply { drawColor(Color.WHITE); drawBitmap(bitmap,0f,0f,null) }
                        recognizer.recognize(opaque,0)
                    } finally { if(opaque!==bitmap) opaque.recycle() }
                    coroutineContext.ensureActive()
                    if(recognized.any { it.text.isNotBlank() && (it.regions.isEmpty() || it.regions.any { r -> r.page!=0 }) }) return null
                    for(line in recognized) tile.remap(line,bounds.outHeight,0)?.let { lines.add(it) }
                    require(lines.size<=100_000) { "Too many receipt lines" }
                } finally { bitmap.recycle() }
            }
            return if(lines.isEmpty()) null else ReadingOrder.arrange(lines)
        } finally { decoder.recycle() }
    }
    private suspend fun recognizePage(bitmap:Bitmap,page:Int):List<ReceiptLine> {
        val tiles=ReceiptTiles.plan(bitmap.width,bitmap.height)
        if(tiles.isEmpty()) return recognizer.recognize(bitmap,page)
        val lines=mutableListOf<ReceiptLine>()
        for(tile in tiles) {
            coroutineContext.ensureActive()
            val crop=Bitmap.createBitmap(bitmap,0,tile.top,bitmap.width,tile.bottom-tile.top)
            try {
                val recognized=recognizer.recognize(crop,page)
                // Unknown geometry cannot safely be assigned to an ownership band.
                if(recognized.any { it.text.isNotBlank() && (it.regions.isEmpty() || it.regions.any { r -> r.page != page }) }) return recognizer.recognize(bitmap,page)
                for(line in recognized) tile.remap(line,bitmap.height,page)?.let { lines.add(it) }
                require(lines.size<=100_000) { "Too many receipt lines" }
            } finally { if(crop!==bitmap) crop.recycle() }
        }
        return if(lines.isEmpty()) recognizer.recognize(bitmap,page) else ReadingOrder.arrange(lines)
    }
    private fun isSectionPdf(file: File): Boolean = file.inputStream().use {
        val header = ByteArray(48)
        val count = it.read(header)
        count > 0 && String(header, 0, count, Charsets.US_ASCII).startsWith("%PDF-1.4\n%Claimly-receipt-sections-v1\n")
    }

    override suspend fun extract(document: DocumentRef): Extraction = operation { source(document) { file ->
        val groups = mutableListOf<List<ReceiptLine>>()
        var lineCount = 0
        var usedEmbedded = false
        val pdf = isPdf(file)
        val regional = recognizeRegions(file)
        if (regional != null) groups.add(regional) else pages(file, ocr = true) { page, bitmap ->
            val visual = recognizePage(bitmap, page)
            val fallback = if (visual.none { it.text.isNotBlank() } && pdf) embedded?.recognize(file, page) else null
            val recognized = EmbeddedTextPolicy.choose(page, visual, fallback)
            coroutineContext.ensureActive()
            lineCount += recognized.size
            require(lineCount <= 100_000) { "Too many receipt lines" }
            if (fallback != null && recognized.isNotEmpty()) usedEmbedded = true
            groups.add(ReadingOrder.arrange(recognized))
        }
        val notes = mutableListOf<String>()
        if (usedEmbedded) notes.add("Embedded PDF text was used for unreadable pages. Check it against the receipt.")
        val lines = if (pdf && isSectionPdf(file)) {
            val reconciled = SectionOverlap.reconcile(groups)
            if (reconciled.uncertain) notes.add("Some section overlaps could not be verified. Check for repeated or missing items.")
            reconciled.lines
        } else groups.flatten()
        LocalReceiptIntelligence.interpret(lines, notes)
    } }
    override suspend fun preview(document:DocumentRef,page:Int,masks:List<PageRect>):ByteArray=operation { source(document) { f -> val out=ByteArrayOutputStream(); pages(f,page,masks) { _,b -> check(b.compress(Bitmap.CompressFormat.PNG,100,out)) }; out.toByteArray() } }
    override suspend fun compileSupportingPdf(entries:List<SupportingEntry>):DocumentRef=operation {
        require(entries.size in 1..100) { "Supporting export requires 1–100 entries" }; require(entries.map { it.reference }.distinct().size==entries.size); require(entries.all { it.grossCents>=0 && it.claimGstCents in 0..it.grossCents })
        val tmp=scratch.create(true)
        try { BoundedOutput(tmp.outputStream(), 31L*1024*1024, "Supporting PDF exceeds 31 MiB even after compression. Split this claim into smaller batches; original receipts are unchanged.").buffered().use { output ->
            val pdf=RasterPdfWriter(output)
            for(entry in entries) { source(entry.document) { f ->
                val density = if (isSectionPdf(f)) 3 else 2
                pages(f,masks=entry.masks,ocr=density == 3) { i,b ->
                coroutineContext.ensureActive()
                val sheet=Bitmap.createBitmap(595 * density,842 * density,Bitmap.Config.ARGB_8888)
                try {
                    val c=Canvas(sheet); c.drawColor(Color.WHITE); c.scale(density.toFloat(),density.toFloat())
                    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; textSize=11f }
                    c.save(); c.clipRect(32,0,563,78); c.drawText("${entry.reference} | Invoice page ${i+1}",32f,35f,paint); c.drawText("Claim AUD ${money(entry.grossCents)} | GST AUD ${money(entry.claimGstCents)}",32f,51f,paint); c.drawText(if(entry.masks.isEmpty()) "Supporting copy" else "Redacted copy",32f,66f,paint); c.restore()
                    val scale=min(531f/b.width,737f/b.height); val w=b.width*scale; val h=b.height*scale
                    val destination=RectF((595-w)/2,82f,(595+w)/2,82+h)
                    c.drawBitmap(b,null,destination,Paint().apply { isFilterBitmap = entry.masks.none { it.page == i } })
                    // Draw again in physical output pixels, without fractional canvas scaling.
                    val outputCanvas=Canvas(sheet)
                    val opaque=Paint().apply { color=Color.BLACK; isAntiAlias=false }
                    entry.masks.filter { it.page==i }.forEach { mask ->
                        val q=mask.outputMask(destination.left.toDouble()*density,destination.top.toDouble()*density,destination.right.toDouble()*density,destination.bottom.toDouble()*density,sheet.width,sheet.height)
                        outputCanvas.drawRect(q.left.toFloat(),q.top.toFloat(),q.right.toFloat(),q.bottom.toFloat(),opaque)
                    }
                    val pixels=IntArray(sheet.width); val context=coroutineContext
                    if (entry.masks.none { it.page == i }) {
                        pdf.jpegPage(sheet.width,sheet.height) { out ->
                            context.ensureActive()
                            check(sheet.compress(Bitmap.CompressFormat.JPEG, 85, out)) { "Could not compress supporting receipt page" }
                            context.ensureActive()
                        }
                    } else pdf.page(sheet.width,sheet.height) { y,row ->
                        context.ensureActive(); sheet.getPixels(pixels,0,sheet.width,0,y,sheet.width,1)
                        for(x in pixels.indices){val v=pixels[x];row[x*3]=(v shr 16).toByte();row[x*3+1]=(v shr 8).toByte();row[x*3+2]=v.toByte()}
                    }
                } finally { sheet.recycle() }
            } } }; pdf.finish()
        }; coroutineContext.ensureActive(); tmp.inputStream().use { access.store("application/pdf",it) } } finally { tmp.delete() }
    }

    private fun money(cents:Long)="${cents/100}.${(cents%100).toString().padStart(2,'0')}"
}
