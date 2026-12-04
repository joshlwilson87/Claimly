package au.org.claimly.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.Extraction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AiSettings(provider: ReceiptAi) {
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
                key = ""
                edit = false
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }
    Panel("Optional OpenAI review") {
        Text(if (configured) "API key saved on this device. Each request asks for your consent."
             else "Local receipt reading works offline. Optional OpenAI review requires a separately billed OpenAI API key.")
        OutlinedButton(enabled = !busy, onClick = { failed = false; edit = true }) {
            Text(if (configured) "Replace API key" else "Configure API key")
        }
        if (configured) TextButton(enabled = !busy, onClick = { store(null) }) { Text("Remove API key") }
    }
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
internal fun AiReceiptControls(provider: ReceiptAi, extraction: Extraction, onApply: (ReceiptAiSuggestion) -> Unit) {
    var configured by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var suggestion by remember { mutableStateOf<ReceiptAiSuggestion?>(null) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(provider) { configured = provider.configured() }
    if (!configured) return
    Panel("Optional OpenAI suggestions") {
        if (job != null) {
            Text("Waiting for OpenAI…")
            TextButton(onClick = { job?.cancel() }) { Text("Cancel AI request") }
        } else OutlinedButton(onClick = { consent = true }) { Text("Ask OpenAI to review") }
        if (failed) Text("AI review unavailable. You can continue with local results.", color = MaterialTheme.colorScheme.error)
        suggestion?.let { answer ->
            val summary = listOfNotNull(answer.merchant, answer.totalCents?.let(::money),
                answer.gstCents?.let { "GST ${money(it)}" }).joinToString(" · ")
            if (summary.isNotBlank()) Text(summary)
            if (answer.categories.isNotEmpty()) Text("${answer.categories.size} item category suggestions")
            if (summary.isBlank() && answer.categories.isEmpty()) Text("OpenAI did not identify a confident change.")
            else TextButton(onClick = { onApply(answer); suggestion = null }) { Text("Use these suggestions") }
        }
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        title = { Text("Send receipt candidates to OpenAI?") },
        text = { Text("This sends merchant and item text plus candidate amounts to OpenAI. It sends no images or payment details. Review the suggestions before saving.") },
        confirmButton = {
            TextButton(onClick = {
                consent = false
                failed = false
                job = scope.launch {
                    try { suggestion = provider.suggest(extraction) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { failed = true }
                    finally { job = null }
                }
            }) { Text("Send once") }
        },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("Keep local") } }
    )
}
