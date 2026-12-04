package au.org.claimly.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import au.org.claimly.data.AndroidKeys
import au.org.claimly.data.EncryptedEnvelope
import au.org.claimly.documents.SectionPdf
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.OutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

internal class ReceiptCaptureDraft(root: File, private val crypto: EncryptedEnvelope) {
    private val directory = File(root, "long-receipt")
    private val manifest = File(directory, "order.enc")
    private fun image(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(directory, "$id.enc")
    }

    fun load(): List<String> = synchronized(draftLock) {
        if (!manifest.exists()) return emptyList()
        val ids = crypto.read(manifest, "receipt-capture-order").decodeToString().lineSequence().filter(String::isNotBlank).toList()
        require(ids.size <= SectionPdf.MAX_SECTIONS && ids.distinct().size == ids.size)
        ids.forEach { check(image(it).isFile) }
        // An interrupted write may have left an unreferenced encrypted image.
        directory.listFiles()?.filter { it != manifest && it.nameWithoutExtension !in ids }?.forEach(File::delete)
        return ids
    }

    fun capture(file: File, current: List<String>, replacing: Int?): List<String> = synchronized(draftLock) {
        val id = UUID.randomUUID().toString()
        val bytes = file.inputStream().use { crypto.bounded(it, MAX_JPEG_BYTES) }
        try {
            dimensions(bytes)
            val previous = replacing?.let(current::get)
            val next = current.toMutableList()
            if (replacing == null) next.add(id) else next[replacing] = id
            require(next.size <= SectionPdf.MAX_SECTIONS)
            val oldBytes = current.filter { it != previous }.sumOf { image(it).length() }
            require(oldBytes + bytes.size <= MAX_DRAFT_BYTES) { "Receipt is too large. Remove a section before adding another." }
            crypto.write(image(id), bytes, "receipt-capture:$id")
            try { update(next) } catch (failure: Throwable) { image(id).delete(); throw failure }
            previous?.let { image(it).delete() }
            return next
        } finally { bytes.fill(0) }
    }

    fun update(ids: List<String>) = synchronized(draftLock) {
        crypto.write(manifest, ids.joinToString("\n").encodeToByteArray(), "receipt-capture-order")
    }

    fun remove(ids: List<String>, index: Int): List<String> = synchronized(draftLock) {
        val next = ids.toMutableList()
        val removed = next.removeAt(index)
        update(next)
        image(removed).delete()
        return next
    }

    fun clear() = synchronized(draftLock) { directory.deleteRecursively() }

    fun thumbnail(id: String, edge: Int): Bitmap {
        val bytes = crypto.read(image(id), "receipt-capture:$id")
        try {
            val (w, h) = dimensions(bytes)
            val sample = generateSequence(1) { it * 2 }.first { maxOf(w, h) / it <= edge * 2 }
            val raw = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }))
            val exif = ExifInterface(bytes.inputStream())
            val transform = Matrix().apply {
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, transform, true)
                .also { if (it !== raw) raw.recycle() }
        } finally { bytes.fill(0) }
    }

    suspend fun pdf(ids: List<String>, output: OutputStream) {
        val pdf = SectionPdf(output)
        for (id in ids) {
            coroutineContext.ensureActive()
            val bytes = crypto.read(image(id), "receipt-capture:$id")
            try {
                val (w, h) = dimensions(bytes)
                val rotation = ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
                pdf.page(bytes, w, h, rotation.takeIf { it in 1..8 } ?: 1)
            } finally { bytes.fill(0) }
        }
        pdf.finish()
    }

    private fun dimensions(bytes: ByteArray): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outMimeType == "image/jpeg" && bounds.outWidth in 1..16000 && bounds.outHeight in 1..16000)
        return bounds.outWidth to bounds.outHeight
    }

    companion object {
        private val draftLock = Any()
        private const val MAX_JPEG_BYTES = 10 * 1024 * 1024
        private const val MAX_DRAFT_BYTES = 24L * 1024 * 1024
        fun open(context: Context) = ReceiptCaptureDraft(
            context.noBackupFilesDir, EncryptedEnvelope(AndroidKeys.load("claimly-capture-draft-v1", true))
        )
    }
}
