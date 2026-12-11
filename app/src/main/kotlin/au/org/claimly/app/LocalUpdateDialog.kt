package au.org.claimly.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File

/** User-driven installation; never grants install permission or installs silently. */
@Composable
internal fun LocalUpdateDialog(activity: MainActivity, onClose: () -> Unit) {
    val staging = remember { UpdateStaging(activity) }
    val scope = rememberCoroutineScope()
    var staged by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val installed = remember { ApkInspector(activity).installed().version }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    staged?.let { staging.discard(it) }
                    staged = null
                    val file = staging.stage(uri)
                    staged = file
                    message = "Verified update: build ${ApkInspector(activity).candidate(file).version}."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "Could not verify APK." }
                finally { busy = false }
            }
        }
    }
    fun install() {
        val file = staged ?: return
        try {
            ApkInspector(activity).validate(file)
            if (!activity.packageManager.canRequestPackageInstalls()) {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.packageName)))
                message = "Allow installs from Claimly, return here and tap Install update again."
                return
            }
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) { message = e.message ?: "Could not open Android installer." }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Claimly updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installed build: $installed")
                Text("Choose a newer signed Claimly APK. Your existing records stay on this device.")
                OutlinedButton(enabled = !busy, onClick = {
                    picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Choose APK") }
                if (busy) CircularProgressIndicator()
                message?.let { Text(it) }
            }
        },
        confirmButton = { TextButton(enabled = !busy && staged != null, onClick = ::install) { Text("Install update") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
