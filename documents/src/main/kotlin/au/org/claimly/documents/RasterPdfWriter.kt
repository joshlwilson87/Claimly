package au.org.claimly.documents

import java.io.OutputStream
import java.util.zip.DeflaterOutputStream

/** Single-image pages; no source PDF objects, text layers, metadata or attachments copied. */
internal class RasterPdfWriter(private val out: OutputStream) {
    private var position=0L
    private val offsets=mutableListOf(0L,0L,0L)
    private val pages=mutableListOf<Int>()
    private var finished=false
    private var failed=false
    private fun bytes(b:ByteArray) { out.write(b); position+=b.size }
    private fun text(s:String)=bytes(s.toByteArray(Charsets.US_ASCII))
    private fun allocate():Int { offsets.add(0); return offsets.lastIndex }
    private fun begin(id:Int) { offsets[id]=position; text("$id 0 obj\n") }
    private fun end()=text("\nendobj\n")
    init { text("%PDF-1.4\n") }
    fun page(width:Int,height:Int,row:(Int,ByteArray)->Unit) =
        writePage(width,height,"FlateDecode") { sink ->
            DeflaterOutputStream(sink).use { zip ->
                val buffer=ByteArray(width*3)
                for(y in 0 until height){row(y,buffer);zip.write(buffer)}
            }
        }

    /** JPEG must be newly encoded from the rendered page. */
    fun jpegPage(width:Int,height:Int,encode:(OutputStream)->Unit) =
        writePage(width,height,"DCTDecode",encode)

    private fun writePage(width:Int,height:Int,filter:String,encode:(OutputStream)->Unit) {
        check(!finished && !failed); require(width in 1..3000 && height in 1..3000); require(pages.size<100)
        failed=true // Remain poisoned if any write or row callback fails.
        val image=allocate(); val length=allocate(); val content=allocate(); val page=allocate()
        begin(image); text("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /$filter /Length $length 0 R >>\nstream\n")
        val start=position
        val sink=object:OutputStream(){ override fun write(b:Int)=bytes(byteArrayOf(b.toByte())); override fun write(b:ByteArray,off:Int,len:Int){out.write(b,off,len);position+=len} }
        encode(sink)
        val size=position-start; text("\nendstream");end()
        begin(length);text(size.toString());end()
        val commands="q\n595 0 0 842 0 0 cm\n/Im0 Do\nQ\n"
        begin(content);text("<< /Length ${commands.length} >>\nstream\n${commands}endstream");end()
        begin(page);text("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Im0 $image 0 R >> >> /Contents $content 0 R >>");end();pages.add(page); failed=false
    }
    fun finish(){check(!finished && !failed);require(pages.isNotEmpty());finished=true
        begin(1);text("<< /Type /Catalog /Pages 2 0 R >>");end()
        begin(2);text("<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" "){"$it 0 R"}}] >>");end()
        val xref=position;text("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
        offsets.drop(1).forEach { require(it in 1..9999999999L);text("${it.toString().padStart(10,'0')} 00000 n \n") }
        text("trailer\n<< /Size ${offsets.size} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n");out.flush()
    }
}
