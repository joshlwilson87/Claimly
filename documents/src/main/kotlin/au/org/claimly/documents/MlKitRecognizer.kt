package au.org.claimly.documents
import android.graphics.Bitmap
import au.org.claimly.contracts.PageRect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

class MlKitRecognizer : LocalTextRecognizer, AutoCloseable {
    private val client=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    override suspend fun recognize(bitmap:Bitmap,page:Int):List<ReceiptLine> {
        // Keep bitmap alive until the underlying ML task finishes, even on cancellation.
        return kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            client.process(InputImage.fromBitmap(bitmap,0)).await().textBlocks.flatMap { it.lines }.map { line ->
                val r=line.boundingBox; val regions=if(r==null) emptyList() else {
                    val l=(r.left.toDouble()/bitmap.width).coerceIn(0.0,1.0); val t=(r.top.toDouble()/bitmap.height).coerceIn(0.0,1.0); val right=(r.right.toDouble()/bitmap.width).coerceIn(0.0,1.0); val bottom=(r.bottom.toDouble()/bitmap.height).coerceIn(0.0,1.0)
                    if(l<right && t<bottom) listOf(PageRect(page,l,t,right,bottom)) else emptyList()
                }; ReceiptLine(line.text,regions)
            }
        }
    }
    override fun close()=client.close()
}
