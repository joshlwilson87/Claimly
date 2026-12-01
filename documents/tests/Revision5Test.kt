package au.org.claimly.documents
import java.io.ByteArrayOutputStream
fun revision5Checks() {
    val bytes=ByteArrayOutputStream(); val out=BoundedOutput(bytes,4)
    out.write(byteArrayOf(1,2,3)); out.write(4)
    check(bytes.toByteArray().contentEquals(byteArrayOf(1,2,3,4)))
    check(runCatching { out.write(5) }.isFailure)
    check(bytes.size()==4)
    check(runCatching { out.write(byteArrayOf(1),0,2) }.isFailure)
    val zero=BoundedOutput(ByteArrayOutputStream(),0); zero.write(byteArrayOf()); check(runCatching { zero.write(1) }.isFailure)
    val writer=RasterPdfWriter(ByteArrayOutputStream()); writer.page(1,1){_,b->b.fill(0)}
    check(runCatching { writer.page(1,2){y,_->if(y==1) error("cancelled") } }.isFailure)
    check(runCatching { writer.finish() }.isFailure)
    check(runCatching { writer.page(1,1){_,_->} }.isFailure)
    println("R05: 8 storage and failure checks passed")
}
