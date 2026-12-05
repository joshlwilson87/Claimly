package au.org.claimly.app

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import au.org.claimly.contracts.DocumentAccess
import au.org.claimly.contracts.DocumentRef
import au.org.claimly.documents.TemporaryDocuments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt

internal data class ReceiptImage(val ordinal: Int, val dataUrl: String)
internal data class ReceiptImageBatch(val context: ReceiptImage?, val images: List<ReceiptImage>)

/** Reads the selected encrypted document only. At most four images are encoded for any request. */
internal class ReceiptVisionImages(private val storage: DocumentAccess, private val cache: File) {
    suspend fun read(ref: DocumentRef, consume: suspend (ReceiptImageBatch) -> Unit) = withContext(Dispatchers.IO) {
        val source = TemporaryDocuments(cache).create(false)
        try {
            storage.read(ref).use { input ->
                source.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var size = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(count > 0 && size <= 32L * 1024 * 1024) { "Receipt exceeds the AI reader's file limit." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            var ordinal = 0
            var previous: ReceiptImage? = null
            val current = ArrayList<ReceiptImage>(3)
            suspend fun flush() {
                if (current.isEmpty()) return
                coroutineContext.ensureActive()
                consume(ReceiptImageBatch(previous, current.toList()))
                previous = current.last()
                current.clear()
            }
            suspend fun add(data: String) {
                coroutineContext.ensureActive()
                require(ordinal < 64) { "Receipt has too many images. Read it offline or split it." }
                current.add(ReceiptImage(++ordinal, data))
                if (current.size == 3) flush()
            }
            val header = source.inputStream().use {
                val bytes = ByteArray(48)
                val count = it.read(bytes).coerceAtLeast(0)
                String(bytes, 0, count, Charsets.US_ASCII)
            }
            when {
                header.startsWith("%PDF-1.4\n%Claimly-receipt-sections-v1\n") -> readSections(source, ::add)
                header.startsWith("%PDF-") -> renderPdf(source, ::add)
                else -> photo(source, ::add)
            }
            require(ordinal > 0)
            flush()
        } finally {
            source.delete()
        }
    }

    /**
     * Existing Claimly captures store each original as a JPEG stream, in page order.
     * Parse only that narrow format and validate every offset before any network request.
     */
    private suspend fun readSections(source: File, add: suspend (String) -> Unit) {
        RandomAccessFile(source, "r").use { file ->
            fun line(): String {
                val result = StringBuilder()
                while (result.length < 512) {
                    val char = file.read()
                    if (char < 0) error("Incomplete long receipt.")
                    if (char == 10) return result.toString()
                    require(char in 32..126)
                    result.append(char.toChar())
                }
                error("Invalid long receipt header.")
            }
            require(line() == "%PDF-1.4" && line() == "%Claimly-receipt-sections-v1")
            val streams = mutableListOf<Pair<Long, Int>>()
            val imageHeader = Regex("<< /Type /XObject /Subtype /Image /Width [0-9]+ /Height [0-9]+ /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ([0-9]+) >>")
            while (true) {
                val objectHeader = line()
                if (objectHeader == "1 0 obj") break
                val id = 3 + streams.size * 3
                require(objectHeader == "$id 0 obj" && streams.size < 48)
                val size = imageHeader.matchEntire(line())?.groupValues?.get(1)?.toIntOrNull()
                require(size != null && size in 4..(10 * 1024 * 1024))
                require(line() == "stream")
                val offset = file.filePointer
                require(offset + size < file.length())
                require(file.readUnsignedShort() == 0xffd8)
                file.seek(offset + size)
                require(line().isEmpty() && line() == "endstream" && line() == "endobj")
                streams.add(offset to size)
                require(line() == "${id + 1} 0 obj")
                fun untilEnd() {
                    repeat(12) { if (line() == "endobj") return }
                    error("Invalid long receipt page.")
                }
                untilEnd()
                require(line() == "${id + 2} 0 obj")
                untilEnd()
            }
            require(streams.isNotEmpty())
            for ((offset, size) in streams) {
                coroutineContext.ensureActive()
                val jpeg = ByteArray(size)
                file.seek(offset)
                file.readFully(jpeg)
                try {
                    val info = ExifInterface(jpeg.inputStream())
                    val bitmap = decodePhoto(
                        { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, it) }, info
                    )
                    add(encode(bitmap))
                } finally { jpeg.fill(0) }
            }
        }
    }

    private suspend fun photo(file: File, add: suspend (String) -> Unit) {
        val info = ExifInterface(file)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outMimeType in setOf("image/jpeg", "image/png") && bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Choose a JPEG, PNG or PDF receipt."
        }
        if (!info.isFlipped && info.rotationDegrees == 0 && bounds.outHeight.toLong() > 3L * bounds.outWidth && bounds.outHeight > 2800) {
            @Suppress("DEPRECATION")
            val decoder = BitmapRegionDecoder.newInstance(file.path, false) ?: error("Could not open the long receipt image.")
            try {
                val band = minOf(2800, maxOf(1200, bounds.outWidth * 2))
                val step = band * 4 / 5
                require((bounds.outHeight.toLong() + step - 1) / step <= 64) { "This image is too long for one AI review." }
                for (top in 0 until bounds.outHeight step step) {
                    coroutineContext.ensureActive()
                    val bottom = minOf(top + band, bounds.outHeight)
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = sample(bounds.outWidth, bottom - top)
                    }
                    add(encode(checkNotNull(decoder.decodeRegion(Rect(0, top, bounds.outWidth, bottom), options))))
                    if (bottom == bounds.outHeight) break
                }
            } finally { decoder.recycle() }
        } else add(encode(decodePhoto({ BitmapFactory.decodeFile(file.path, it) }, info)))
    }

    private suspend fun renderPdf(file: File, add: suspend (String) -> Unit) {
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { PdfRenderer(fd) } catch (failure: Throwable) { fd.close(); throw failure }
        renderer.use {
            require(it.pageCount in 1..48) { "AI reading supports PDFs with up to 48 pages. Read this file offline or split it." }
            for (index in 0 until it.pageCount) {
                coroutineContext.ensureActive()
                val data = it.openPage(index).use { page ->
                    val scale = minOf(2800.0 / maxOf(page.width, page.height), sqrt(6_000_000.0 / (page.width.toDouble() * page.height)))
                    val bitmap = Bitmap.createBitmap(maxOf(1, (page.width * scale).toInt()),
                        maxOf(1, (page.height * scale).toInt()), Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    } catch (failure: Throwable) { bitmap.recycle(); throw failure }
                    encode(bitmap)
                }
                add(data)
            }
        }
    }

    private fun sample(width: Int, height: Int): Int {
        require(width > 0 && height > 0)
        var value = 1
        while (maxOf(width, height).toLong() > 3000L * value ||
            width.toLong() * height / value / value > 6_000_000L) value *= 2
        return value
    }

    private fun decodePhoto(decode: (BitmapFactory.Options) -> Bitmap?, exif: ExifInterface): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(bounds)
        val original = checkNotNull(decode(BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }))
        try {
            val transform = Matrix().apply {
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            return Bitmap.createBitmap(original, 0, 0, original.width, original.height, transform, true)
                .also { if (it !== original) original.recycle() }
        } catch (failure: Throwable) { original.recycle(); throw failure }
    }

    private fun encode(bitmap: Bitmap): String {
        try {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
            if (output.size() > 2 * 1024 * 1024) {
                output.reset()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 78, output))
            }
            if (output.size() > 2 * 1024 * 1024) throw IOException("A receipt image is too large for AI reading.")
            // A fresh JPEG encode removes source EXIF and other image metadata.
            return "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } finally { bitmap.recycle() }
    }
}
