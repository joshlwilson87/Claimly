package au.org.claimly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AiSettings(provider: ReceiptAi) {
    var preference by remember(provider) { mutableStateOf(provider.preference()) }
    var confirmAi by remember { mutableStateOf(false) }
    val usage = provider.usage()
    val estimatedUsd = (usage.inputTokens * .75 + usage.outputTokens * 4.50) / 1_000_000
    var configured by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(provider) { configured = provider.configured() }
    fun store(value: String?) {
        busy = true
        failed = false
        scope.launch {
            try {
                provider.setKey(value)
                configured = provider.configured()
                preference = provider.preference()
                key = ""
                edit = false
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    fun prefer(value: ReceiptReadPreference) {
        scope.launch {
            try {
                provider.setPreference(value)
                preference = value
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
        }
    }
    Panel("Smart Reader") {
        Text(if (configured) "OpenAI key configured on this device."
             else "Offline reading is available. Image-based AI uses a separately billed OpenAI API key.")
        listOf(
            ReceiptReadPreference.ASK to "Ask each time",
            ReceiptReadPreference.OFFLINE to "Prefer offline reading",
            ReceiptReadPreference.AI to "Prefer AI Smart Reader"
        ).forEach { (value, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = preference == value, enabled = value != ReceiptReadPreference.AI || configured,
                    onClick = { if (value == ReceiptReadPreference.AI) confirmAi = true else prefer(value) })
                Text(label)
            }
        }
        if (usage.requests > 0) {
            Text("${usage.requests} API requests · ${usage.inputTokens} input · ${usage.outputTokens} output tokens")
            Text("Estimated cost: USD " + String.format(Locale.US, "%.4f", estimatedUsd))
        }
        if (failed && !edit) Text("Could not update Smart Reader settings.", color = MaterialTheme.colorScheme.error)
        OutlinedButton(enabled = !busy, onClick = { failed = false; edit = true }) {
            Text(if (configured) "Replace API key" else "Configure API key")
        }
        if (configured) TextButton(enabled = !busy, onClick = { store(null) }) { Text("Remove API key") }
    }
    if (confirmAi) AlertDialog(
        onDismissRequest = { confirmAi = false },
        title = { Text("Prefer AI Smart Reader?") },
        text = { Text("When you capture or import a receipt, Claimly will send its photographs or rendered PDF pages to OpenAI for reading. Images can contain private details. API charges may apply. You can change this preference at any time.") },
        confirmButton = { TextButton(onClick = { confirmAi = false; prefer(ReceiptReadPreference.AI) }) { Text("Allow for future receipts") } },
        dismissButton = { TextButton(onClick = { confirmAi = false }) { Text("Cancel") } }
    )
    if (edit) AlertDialog(
        onDismissRequest = { if (!busy) { edit = false; key = "" } },
        title = { Text("OpenAI API key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(key, { key = it.take(493) }, label = { Text("API key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (failed) Text("Could not save the API key. Check its format.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = !busy && key.isNotBlank(), onClick = { store(key.trim()) }) { Text("Save key") } },
        dismissButton = { TextButton(enabled = !busy, onClick = { edit = false; key = "" }) { Text("Cancel") } }
    )
}

@Composable
internal fun ReceiptReadOptions(
    configured: Boolean,
    reading: Boolean,
    progress: String,
    reviewOpen: Boolean,
    aiResult: Boolean,
    onAi: () -> Unit,
    onOffline: () -> Unit,
    onCancel: () -> Unit,
    onDiscard: () -> Unit
) {
    var consent by remember { mutableStateOf(false) }
    var replaceOffline by remember { mutableStateOf(false) }
    Panel("Smart Reader") {
        if (reading) {
            Text(progress)
            LinearProgressIndicator()
            TextButton(onClick = onCancel) { Text("Cancel reading") }
        } else {
            if (configured && !aiResult) PrimaryAction(if (reviewOpen) "Retry with AI" else "Read with AI", true) { consent = true }
            if (!reviewOpen || aiResult) {
                OutlinedButton(onClick = { if (reviewOpen) replaceOffline = true else onOffline() }) { Text("Read offline") }
            }
            if (!reviewOpen) TextButton(onClick = onDiscard) { Text("Close receipt reading") }
        }
    }
    if (replaceOffline) AlertDialog(
        onDismissRequest = { replaceOffline = false },
        title = { Text("Replace the current review with offline reading?") },
        text = { Text("A successful offline read will replace unsaved review fields.") },
        confirmButton = { TextButton(onClick = { replaceOffline = false; onOffline() }) { Text("Read offline") } },
        dismissButton = { TextButton(onClick = { replaceOffline = false }) { Text("Cancel") } }
    )
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Send receipt images to OpenAI?") },
        text = { Text("Claimly will send photographs or rendered PDF pages of this receipt. Images may contain private details, and API charges may apply." +
            if (reviewOpen) " A successful reading will replace the current unsaved review fields." else "") },
        confirmButton = { TextButton(onClick = { consent = false; onAi() }) { Text("Send images and read") } },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Cancel") } }
    )
}
