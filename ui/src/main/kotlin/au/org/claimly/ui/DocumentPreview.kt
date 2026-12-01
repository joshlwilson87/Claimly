package au.org.claimly.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Preview bytes are assumed to be a bitmap encoded as PNG/JPEG; see change requests. */
@Composable
internal fun DocumentPreview(actions: ClaimActions, ref: DocumentRef, masks: List<PageRect> = emptyList(), onMasks: ((List<PageRect>) -> Unit)? = null) {
    var page by remember(ref) { mutableStateOf(0) }
    var retry by remember(ref) { mutableStateOf(0) }
    var drawing by remember(ref,page) { mutableStateOf(false) }
    var start by remember(ref,page) { mutableStateOf<Offset?>(null) }
    var end by remember(ref,page) { mutableStateOf<Offset?>(null) }
    val latestMasks by rememberUpdatedState(masks)
    val latestChange by rememberUpdatedState(onMasks)
    val result by produceState<Result<android.graphics.Bitmap>?>(null, actions, ref, page, retry) {
        value=null
        try {
            val bytes=actions.preview(ref,page,emptyList())
            value=Result.success(withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: error("Unsupported preview format") })
        } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { value=Result.failure(e) }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled=page>0,onClick={page--}) { Text("Previous") }
        Text("Page ${page+1}",modifier=Modifier.padding(top=12.dp))
        OutlinedButton(enabled=result?.isSuccess==true && page<Int.MAX_VALUE-1,onClick={page++}) { Text("Next") }
    }
    val bitmap=result?.getOrNull()
    if(bitmap==null) {
        if(result==null) LinearProgressIndicator(Modifier.fillMaxWidth()) else {
            Text("Preview unavailable. This page may not exist.")
            TextButton(onClick={retry++}) {Text("Retry preview")}
        }
    } else {
        if(onMasks!=null) {
            FilterChip(selected=drawing,onClick={drawing=!drawing},label={Text("Draw redaction")})
            Text("Drag across private information. Black areas are proposed export masks, not changes to the original.")
        }
        Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat()/bitmap.height)) {
            Image(bitmap.asImageBitmap(),contentDescription="Original document page ${page+1}",modifier=Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
            Canvas(Modifier.matchParentSize().then(if(drawing && onMasks!=null) Modifier.pointerInput(ref,page) {
                fun norm(p:Offset)=Offset((p.x/size.width).coerceIn(0f,1f),(p.y/size.height).coerceIn(0f,1f))
                detectDragGestures(onDragStart={start=norm(it);end=start},onDragCancel={start=null;end=null},onDragEnd={
                    val a=start; val b=end
                    if(a!=null && b!=null) normalizedMask(page,a.x.toDouble(),a.y.toDouble(),b.x.toDouble(),b.y.toDouble())?.let { latestChange?.invoke(latestMasks+it) }
                    start=null;end=null
                }) { change,_ -> change.consume();end=norm(change.position) }
            } else Modifier)) {
                masks.filter {it.page==page}.forEach { r -> drawRect(Color.Black,Offset((r.left*size.width).toFloat(),(r.top*size.height).toFloat()),Size(((r.right-r.left)*size.width).toFloat(),((r.bottom-r.top)*size.height).toFloat())) }
                val a=start;val b=end
                if(a!=null && b!=null) drawRect(Color.Black.copy(alpha=.65f),Offset(minOf(a.x,b.x)*size.width,minOf(a.y,b.y)*size.height),Size(kotlin.math.abs(a.x-b.x)*size.width,kotlin.math.abs(a.y-b.y)*size.height))
            }
        }
    }
    if(onMasks!=null) {
        Text("${masks.size} proposed redactions")
        TextButton(enabled=masks.isNotEmpty(),onClick={onMasks(masks.dropLast(1))}) {Text("Undo last redaction")}
        TextButton(enabled=masks.any{it.page==page},onClick={onMasks(masks.filterNot{it.page==page})}) {Text("Clear this page")}
    }
}
