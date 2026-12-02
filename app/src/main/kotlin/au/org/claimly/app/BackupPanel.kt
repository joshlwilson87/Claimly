package au.org.claimly.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import au.org.claimly.ui.Panel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.InputStream

@Composable
internal fun BackupPanel(
    services: RuntimeServices,
    restore: suspend (CharArray, () -> InputStream) -> Unit,
    setupBusy: Boolean,
    onBusy: (Boolean) -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var restoreUri by rememberSaveable { mutableStateOf<String?>(null) }
    var exportDialog by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<CharArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    fun setBusy(value: Boolean) {
        busy = value
        onBusy(value)
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val password = pendingExportPassword
        pendingExportPassword = null
        if (uri == null || password == null) {
            password?.fill('\u0000')
            if (uri != null) {
                error = true
                message = "Backup creation was interrupted. Start a new backup."
            }
            setBusy(false)
        } else scope.launch {
            try {
                services.writeBackup(password) {
                    requireNotNull(resolver.openOutputStream(uri, "wt"))
                }
                message = "Encrypted backup saved."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = true
                message = "Could not save the backup. Check available storage and try again."
            } finally {
                password.fill('\u0000')
                setBusy(false)
            }
        }
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        restoreUri = uri?.toString()
        setBusy(uri != null)
    }
    DisposableEffect(Unit) {
        onDispose { pendingExportPassword?.fill('\u0000') }
    }

    Panel("Encrypted backup") {
        OutlinedButton(
            onClick = { message = null; error = false; exportDialog = true; setBusy(true) },
            enabled = !setupBusy && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Create encrypted backup") }
        OutlinedButton(
            onClick = { message = null; error = false; setBusy(true); restorePicker.launch(arrayOf("*/*")) },
            enabled = !setupBusy && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Restore encrypted backup") }
        message?.let {
            Text(it, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
        if (busy && restoreUri == null && !exportDialog) LinearProgressIndicator(Modifier.fillMaxWidth())
    }

    if (exportDialog) BackupPasswordDialog(
        restoring = false,
        onDismiss = { exportDialog = false; setBusy(false) }
    ) { password ->
        exportDialog = false
        pendingExportPassword = password
        exportPicker.launch("Claimly-backup.claimly")
    }

    restoreUri?.let { storedUri ->
        BackupPasswordDialog(
            restoring = true,
            onDismiss = { restoreUri = null; setBusy(false) }
        ) { password ->
            restoreUri = null
            setBusy(true)
            scope.launch {
                try {
                    restore(password) { requireNotNull(resolver.openInputStream(Uri.parse(storedUri))) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: RestoreDeviceAuthenticationRequired) {
                    error = true
                    message = "Set up a device screen lock before restoring this backup."
                } catch (_: Exception) {
                    error = true
                    message = "Restore failed. Check the backup file and password. Your current data is still active."
                } finally {
                    password.fill('\u0000')
                    setBusy(false)
                }
            }
        }
    }
}

@Composable
private fun BackupPasswordDialog(restoring: Boolean, onDismiss: () -> Unit, onConfirm: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (restoring) "Replace data from backup" else "Create encrypted backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (restoring) "This replaces the active receipts, claims, templates, and settings."
                    else "Use at least 12 characters. You’ll need this password to restore the backup."
                )
                OutlinedTextField(
                    password, { password = it }, label = { Text("Backup password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true
                )
                if (!restoring) OutlinedTextField(
                    confirmation, { confirmation = it }, label = { Text("Confirm password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.length in 12..1024 && (restoring || password == confirmation),
                onClick = { onConfirm(password.toCharArray()) }
            ) { Text(if (restoring) "Replace and restore" else "Choose where to save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
