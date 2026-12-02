package au.org.claimly.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.BatchKind
import au.org.claimly.data.PrivateConfiguration
import au.org.claimly.data.PrivateSettings
import au.org.claimly.ui.ClaimlyTheme
import au.org.claimly.ui.Panel
import au.org.claimly.ui.PrimaryAction
import au.org.claimly.ui.label
import kotlinx.coroutines.*

@Composable fun SetupScreen(configuration: PrivateConfiguration, onDone: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<PrivateSettings?>(null) }
    var percent by remember { mutableStateOf("") }
    var appLock by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var approved by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(BatchKind.MDBA) }
    var available by remember { mutableStateOf(emptySet<BatchKind>()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(configuration) {
        try {
            val initial = withContext(Dispatchers.IO) { configuration.settings() to BatchKind.entries.filter(configuration::hasTemplate).toSet() }
            appLock = initial.first.appLockEnabled; settings = initial.first; percent = initial.first.vehiclePercent.orEmpty(); available = initial.second
        } catch (e: CancellationException) { throw e } catch (_: Exception) { error = "Could not read private settings." } finally { busy = false }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val selected = kind; val confirmed = approved
            busy = true; error = null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        configuration.importTemplate(selected, requireNotNull(resolver.openInputStream(uri)), confirmed)
                    }
                    available = available + selected; approved = false
                } catch (e: CancellationException) { throw e } catch (_: Exception) { error = "Template import failed. Check the workbook format." } finally { busy = false }
            }
        }
    }
    ClaimlyTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Private setup", style = MaterialTheme.typography.headlineMedium)
                    Panel("Vehicle") {
                        OutlinedTextField(
                            percent, { percent = it }, label = { Text("Business use (%) · optional") },
                            enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Panel("Privacy") {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(appLock, { appLock = it }, enabled = !busy)
                            Text("Require device authentication when opening Claimly")
                        }
                    }
                    Panel("Blank claim templates") {
                        Text("Remove historical entries and private information before importing.")
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(approved, { approved = it }, enabled = !busy)
                            Text("I confirm the selected workbook is a blank approved template.")
                        }
                        BatchKind.entries.forEach { target ->
                            OutlinedButton(
                                onClick = {
                                    kind = target
                                    picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                                },
                                enabled = approved && !busy && settings != null,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("${if (target in available) "Replace" else "Import"} ${target.label()} template") }
                        }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                HorizontalDivider()
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    PrimaryAction("Continue to Claimly", !busy && settings != null) {
                        busy = true; error = null
                        scope.launch {
                            try {
                                if (appLock) require(DeviceAuthentication.available(context)) { "Device authentication unavailable" }
                                val updated = requireNotNull(settings).copy(appLockEnabled = appLock, vehiclePercent = percent.trim().takeIf { it.isNotEmpty() }, setupCompleted = true)
                                withContext(Dispatchers.IO) { configuration.save(updated) }
                                onDone()
                            } catch (e: CancellationException) { throw e } catch (_: Exception) { error = "Could not save settings. Check the percentage and ensure device authentication is configured." } finally { busy = false }
                        }
                    }
                }
            }
        }
    }
}
