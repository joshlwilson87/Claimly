package au.org.claimly.documents
import java.io.ByteArrayOutputStream
import java.io.File
fun revision4Checks(){
    val out=ByteArrayOutputStream(); val writer=RasterPdfWriter(out)
    writer.page(2,2){y,b->b.fill(if(y==0) 0 else 127)}
    writer.page(2,2){_,b->b.fill(255.toByte())};writer.finish()
    val raw=out.toByteArray();val s=raw.toString(Charsets.ISO_8859_1)
    check(s.startsWith("%PDF-1.4"));check("/Count 2" in s);check("/Font" !in s)
    val x=s.substringAfterLast("startxref\n").substringBefore('\n').toInt();check(s.substring(x).startsWith("xref\n"))
    val lines=s.substring(x).lines();val count=lines[1].substringAfter(' ').toInt()
    for(i in 1 until count){val offset=lines[i+2].substringBefore(' ').toInt();check(s.substring(offset).startsWith("$i 0 obj"))}
    check(runCatching{writer.finish()}.isFailure);check(runCatching{writer.page(1,1){_,_->}}.isFailure)
    check(runCatching{RasterPdfWriter(ByteArrayOutputStream()).finish()}.isFailure)
    File("/tmp/claimly-r04-test.pdf").writeBytes(raw)
    println("R04 PDF structure and lifecycle checks passed")
}
