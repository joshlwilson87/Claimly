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
internal fun LocalUpdateDialog(
    activity: MainActivity,
    updater: RemoteUpdateSource,
    startupRelease: RemoteUpdateSource.Release?,
    onClose: () -> Unit
) {
    val staging = remember { UpdateStaging(activity) }
    val scope = rememberCoroutineScope()
    var stagedPath by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val staged = stagedPath?.let(::File)
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val inspector = remember { ApkInspector(activity) }
    val installed = remember { inspector.installed().version }
    var release by remember { mutableStateOf(startupRelease) }
    var progress by remember { mutableStateOf<Float?>(null) }
    fun updateAction(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                message = "Could not reach the update server. Check your connection and try again."
            } catch (e: org.json.JSONException) {
                message = "The server returned unreadable update information."
            } catch (e: Exception) {
                message = e.message ?: "Could not verify the update."
            } finally {
                busy = false
                progress = null
            }
        }
    }

    fun checkForUpdates() = updateAction {
        release = null
        release = updater.check(updater.feed)
        if (release == null) message = "You're up to date."
    }

    fun download(candidate: RemoteUpdateSource.Release) = updateAction {
        staged?.let { staging.discard(it) }
        stagedPath = null
        progress = 0f
        stagedPath = updater.download(candidate) { progress = it }.absolutePath
        message = "Build ${candidate.version} verified. Install when you're ready."
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) updateAction {
            staged?.let { staging.discard(it) }
            stagedPath = null
            val file = staging.stage(uri)
            stagedPath = file.absolutePath
            val version = withContext(Dispatchers.IO) { inspector.candidate(file).version }
            message = "Verified update: build $version."
        }
    }
    fun install() {
        val file = staged ?: return
        updateAction {
            withContext(Dispatchers.IO) { inspector.validate(file) }
            if (!activity.packageManager.canRequestPackageInstalls()) {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.packageName)))
                message = "Allow installs from Claimly, return here and tap Install update again."
                return@updateAction
            }
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Claimly updates") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installed build: $installed")
                if (updater.feed.isBlank()) {
                    Text("Online updates are unavailable for this build.")
                } else {
                    OutlinedButton(enabled = !busy, onClick = ::checkForUpdates,
                        modifier = Modifier.fillMaxWidth()) { Text("Check for updates") }
                }
                release?.let { candidate ->
                    Text("Update available: build ${candidate.version}")
                    Button(enabled = !busy, onClick = { download(candidate) },
                        modifier = Modifier.fillMaxWidth()) { Text("Download update") }
                }
                OutlinedButton(enabled = !busy, onClick = {
                    picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Choose APK") }
                val downloaded = progress
                if (downloaded != null) {
                    LinearProgressIndicator(progress = { downloaded }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading: ${(downloaded * 100).toInt()}%")
                } else if (busy) CircularProgressIndicator()
                message?.let { Text(it) }
            }
        },
        confirmButton = { TextButton(enabled = !busy && staged != null, onClick = ::install) { Text("Install update") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Close") } }
    )
}
