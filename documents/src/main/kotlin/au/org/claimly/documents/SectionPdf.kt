package au.org.claimly.documents

import java.io.OutputStream

/** One full-resolution JPEG per page. No resampling, cropping, or destructive stitching. */
internal class SectionPdf(private val output: OutputStream) {
    private val offsets = mutableListOf(0L, 0L, 0L)
    private val pages = mutableListOf<Int>()
    private var position = 0L
    private fun write(bytes: ByteArray) { output.write(bytes); position += bytes.size }
    private fun text(value: String) = write(value.toByteArray(Charsets.US_ASCII))
    private fun obj(id: Int) { offsets[id] = position; text("$id 0 obj\n") }
    private fun end() = text("\nendobj\n")
    init { text("%PDF-1.4\n%Claimly-receipt-sections-v1\n") }

    fun page(jpeg: ByteArray, width: Int, height: Int, orientation: Int) {
        require(pages.size < MAX_SECTIONS && width in 1..16000 && height in 1..16000)
        require(orientation in 1..8 && jpeg.size >= 4 && jpeg[0] == 0xff.toByte() && jpeg[1] == 0xd8.toByte())
        val image = offsets.size
        repeat(3) { offsets.add(0) }
        val content = image + 1
        val page = image + 2
        val w = if (orientation >= 5) height else width
        val h = if (orientation >= 5) width else height
        // Limit page point dimensions while retaining the original embedded image and aspect ratio.
        val pw = maxOf(1, (w.toLong() * 1000 / maxOf(w, h)).toInt())
        val ph = maxOf(1, (h.toLong() * 1000 / maxOf(w, h)).toInt())
        val matrix = when (orientation) {
            2 -> "-$pw 0 0 $ph $pw 0"
            3 -> "-$pw 0 0 -$ph $pw $ph"
            4 -> "$pw 0 0 -$ph 0 $ph"
            5 -> "0 -$ph -$pw 0 $pw $ph"
            6 -> "0 -$ph $pw 0 0 $ph"
            7 -> "0 $ph $pw 0 0 0"
            8 -> "0 $ph -$pw 0 $pw 0"
            else -> "$pw 0 0 $ph 0 0"
        }
        obj(image)
        text("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
        write(jpeg)
        text("\nendstream")
        end()
        val commands = "q\n$matrix cm\n/Receipt Do\nQ\n"
        obj(content); text("<< /Length ${commands.length} >>\nstream\n${commands}endstream"); end()
        obj(page)
        text("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pw $ph] /Resources << /XObject << /Receipt $image 0 R >> >> /Contents $content 0 R >>")
        end()
        pages.add(page)
    }

    fun finish() {
        require(pages.isNotEmpty())
        obj(1); text("<< /Type /Catalog /Pages 2 0 R >>"); end()
        obj(2); text("<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>"); end()
        val xref = position
        text("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        offsets.drop(1).forEach { text("${it.toString().padStart(10,'0')} 00000 n \n") }
        text("trailer\n<< /Size ${offsets.size} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    }

    companion object { const val MAX_SECTIONS = 48 }
}
