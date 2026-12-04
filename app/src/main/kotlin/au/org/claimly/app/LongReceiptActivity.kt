package au.org.claimly.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import au.org.claimly.documents.SectionPdf
import au.org.claimly.ui.ClaimlyTheme
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.abs

class LongReceiptActivity : ComponentActivity() {
    private var permitted by mutableStateOf(false)
    private var capture by mutableStateOf<ImageCapture?>(null)
    private var boundCamera by mutableStateOf<Camera?>(null)
    private var sections by mutableStateOf(emptyList<String>())
    private var busy by mutableStateOf(true)
    private var ready by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var torch by mutableStateOf(false)
    private var replacement by mutableStateOf<Int?>(null)
    private var review by mutableStateOf(false)
    private lateinit var draft: ReceiptCaptureDraft
    private lateinit var preview: PreviewView
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permitted = granted
        if (granted) attachCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        permitted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        lifecycleScope.launch {
            try {
                val restored = withContext(Dispatchers.IO) {
                    draft = ReceiptCaptureDraft.open(this@LongReceiptActivity)
                    draft.load()
                }
                sections = restored
                ready = true
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = "Could not open the encrypted capture draft."
            } finally { busy = false }
        }
        setContent { ClaimlyTheme { Screen() } }
        if (permitted) attachCamera()
    }

    private fun attachCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (isDestroyed || isFinishing) return@addListener
            try {
                val provider = future.get()
                val view = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                val still = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(90).build()
                boundCamera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, view, still)
                capture = still
            } catch (_: Exception) {
                error = "Could not start the rear camera. You can still finish saved sections."
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("MissingPermission")
    private fun takeSection() {
        val still = capture ?: return
        if (busy || !permitted || (replacement == null && sections.size >= SectionPdf.MAX_SECTIONS)) return
        val old = sections
        val replacing = replacement
        val file = try { File.createTempFile("long-receipt-", ".jpg", cacheDir) }
            catch (_: Exception) { error = "Capture storage is unavailable."; return }
        busy = true
        error = null
        preview.display?.let { still.targetRotation = it.rotation }
        try {
            still.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onError(exception: ImageCaptureException) {
                        file.delete()
                        busy = false
                        error = "Could not capture the section. Try again."
                    }

                    override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                        if (isDestroyed || isFinishing) { file.delete(); return }
                        lifecycleScope.launch {
                            try {
                                sections = withContext(Dispatchers.IO) {
                                    if (file.length() == 0L) error("Empty capture")
                                    draft.capture(file, old, replacing)
                                }
                                replacement = null
                            } catch (failure: Exception) {
                                if (failure is CancellationException) throw failure
                                error = failure.message ?: "Could not keep this section."
                            } finally { file.delete(); busy = false }
                        }
                    }
                })
        } catch (_: Exception) {
            file.delete(); busy = false; error = "Could not capture the section."
        }
    }

    private fun edit(operation: () -> List<String>) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try { sections = withContext(Dispatchers.IO) { operation() }; replacement = null }
            catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = "Could not change the saved capture order."
            } finally { busy = false }
        }
    }

    private fun finishReceipt() {
        if (busy || sections.isEmpty()) return
        busy = true
        val order = sections
        lifecycleScope.launch {
            try {
                val app = application as ClaimlyApplication
                val services = app.currentRuntime.value?.services ?: app.runtime.await().services
                val ref = services.access {
                    val file = File.createTempFile("long-receipt-", ".pdf", cacheDir)
                    try {
                        file.outputStream().buffered().use { draft.pdf(order, it) }
                        val result = file.inputStream().use { services.storage.store("application/pdf", it) }
                        draft.clear()
                        result
                    } finally { file.delete() }
                }
                setResult(RESULT_OK, Intent().putExtra(DOCUMENT_ID, ref.id))
                finish()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                error = "Could not finish the receipt. Your captured sections are still saved."
            } finally { busy = false }
        }
    }

    @Composable
    private fun Screen() {
        var cancel by remember { mutableStateOf(false) }
        BackHandler { if (!busy) cancel = true }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Long receipt", style = MaterialTheme.typography.headlineSmall)
                Text("${sections.size} of ${SectionPdf.MAX_SECTIONS} sections")
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (permitted && !review) {
                        AndroidView({ preview }, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().pointerInput(boundCamera) {
                            detectTapGestures { point ->
                                val target = preview.meteringPointFactory.createPoint(point.x, point.y)
                                boundCamera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(target).build())
                            }
                        })
                        Box(Modifier.fillMaxWidth(.72f).fillMaxHeight(.84f).align(Alignment.Center)
                            .border(2.dp, MaterialTheme.colorScheme.primary))
                        sections.lastOrNull()?.takeIf { replacement == null }?.let { id ->
                            val image = sectionImage(id, 300)
                            image?.let {
                                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(.72f).height(75.dp).align(Alignment.TopCenter),
                                    contentScale = ContentScale.Crop, alpha = .45f, alignment = Alignment.BottomCenter)
                            }
                        }
                    } else if (!review) {
                        Button(onClick = { permission.launch(Manifest.permission.CAMERA) }, modifier = Modifier.align(Alignment.Center)) {
                            Text("Allow camera")
                        }
                    } else {
                        val selected = sections.getOrNull(replacement ?: sections.lastIndex)
                        selected?.let { sectionImage(it, 920) }?.let {
                            Image(it.asImageBitmap(), "Selected receipt section", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                    }
                }
                if (!review) Text(if (sections.isEmpty()) "Start at the top. Keep both edges inside the guide."
                    else "Move down. Include several lines from the previous section.")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(sections, key = { _, id -> id }) { index, id ->
                        val thumbnail = sectionImage(id, 120)
                        OutlinedButton(onClick = { replacement = index; review = true }, enabled = !busy,
                            modifier = Modifier.width(78.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.height(48.dp), contentScale = ContentScale.Fit) }
                                Text((index + 1).toString())
                            }
                        }
                    }
                }
                if (review) {
                    val selected = replacement
                    if (selected != null && selected in sections.indices) {
                        val thumbnail = sectionImage(sections[selected], 120)
                        var needsFocusReview by remember(thumbnail) { mutableStateOf(false) }
                        LaunchedEffect(thumbnail) {
                            needsFocusReview = thumbnail?.let { withContext(Dispatchers.Default) { lowDetail(it) } } ?: false
                        }
                        if (needsFocusReview) Text("Low detail detected. Check focus and lighting.")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(enabled = !busy && selected > 0, onClick = { move(selected, -1) }) { Text("Earlier") }
                            TextButton(enabled = !busy && selected < sections.lastIndex, onClick = { move(selected, 1) }) { Text("Later") }
                            TextButton(enabled = !busy, onClick = { review = false }) { Text("Retake") }
                            TextButton(enabled = !busy, onClick = {
                                val order = sections
                                edit { draft.remove(order, selected) }
                            }) { Text("Remove") }
                        }
                    }
                    OutlinedButton(enabled = !busy, onClick = { replacement = null; review = false }) { Text("Capture another") }
                    Button(enabled = !busy && sections.isNotEmpty(), onClick = ::finishReceipt, modifier = Modifier.fillMaxWidth()) {
                        Text("Save and read receipt")
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !busy && boundCamera?.cameraInfo?.hasFlashUnit() == true, onClick = {
                            val next = !torch
                            boundCamera?.cameraControl?.enableTorch(next)
                            torch = next
                        }) { Text(if (torch) "Torch on" else "Torch off") }
                        OutlinedButton(enabled = !busy && sections.isNotEmpty(), onClick = { review = true }) { Text("Review sections") }
                    }
                    Button(
                        enabled = ready && !busy && capture != null && (replacement != null || sections.size < SectionPdf.MAX_SECTIONS),
                        onClick = ::takeSection, modifier = Modifier.fillMaxWidth()
                    ) { Text(if (replacement == null) "Capture section" else "Retake section ${replacement!! + 1}") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(enabled = !busy, onClick = { cancel = true }) { Text("Cancel capture") }
            }
        }
        if (cancel) AlertDialog(
            onDismissRequest = { cancel = false },
            title = { Text("Leave long receipt capture?") },
            confirmButton = { TextButton(onClick = { finish() }) { Text("Keep draft") } },
            dismissButton = {
                TextButton(onClick = {
                    cancel = false
                    busy = true
                    lifecycleScope.launch {
                        if (::draft.isInitialized) withContext(Dispatchers.IO) { draft.clear() }
                        finish()
                    }
                }) { Text("Discard sections") }
            }
        )
    }

    private fun move(index: Int, direction: Int) {
        val next = sections.toMutableList()
        java.util.Collections.swap(next, index, index + direction)
        edit { draft.update(next); next }
    }

    @Composable private fun sectionImage(id: String, edge: Int): Bitmap? {
        var image by remember(id, edge) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(id, edge) {
            image = withContext(Dispatchers.IO) { runCatching { draft.thumbnail(id, edge) }.getOrNull() }
        }
        return image
    }

    private fun lowDetail(bitmap: Bitmap): Boolean {
        var change = 0L
        var samples = 0
        for (y in 1 until bitmap.height step 2) for (x in 1 until bitmap.width step 2) {
            val current = bitmap.getPixel(x, y) and 255
            change += abs(current - (bitmap.getPixel(x - 1, y) and 255))
            samples++
        }
        return samples == 0 || change < 5L * samples
    }

    companion object { const val DOCUMENT_ID = "claimly.longReceiptDocumentId" }
}
