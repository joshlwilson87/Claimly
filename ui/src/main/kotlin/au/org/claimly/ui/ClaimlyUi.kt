package au.org.claimly.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.activity.compose.BackHandler
import java.util.UUID

private fun id() = UUID.randomUUID().toString()

@Composable
fun ClaimlyApp(actions: ClaimActions, platform: ClaimlyPlatform? = null, vehiclePercent: String? = null, onSettings: (() -> Unit)? = null, onUpdates: (() -> Unit)? = null) {
    ClaimlyTheme {
        ClaimlyHome(actions, platform, vehiclePercent, onSettings, onUpdates)
    }
}

@Composable
private fun ClaimlyHome(
    actions: ClaimActions,
    platform: ClaimlyPlatform?,
    vehiclePercent: String?,
    onSettings: (() -> Unit)?,
    onUpdates: (() -> Unit)?
) {
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var invoices by remember { mutableStateOf(emptyList<Invoice>()) }
    var batches by remember { mutableStateOf(emptyList<Batch>()) }
    var accounts by remember { mutableStateOf(emptyList<String>()) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Home") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var freshRead by remember { mutableStateOf<String?>(null) }
    var readJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var readProgress by remember { mutableStateOf("") }
    var readError by remember { mutableStateOf<String?>(null) }
    var aiResult by remember { mutableStateOf(false) }
    var reviewRevision by remember { mutableIntStateOf(0) }
    var offlineResult by remember { mutableStateOf<Pair<DocumentRef, Extraction>?>(null) }
    var imported by remember { mutableStateOf<Pair<DocumentRef,Extraction>?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = invoices.firstOrNull { it.id == selectedId }
    var batchId by rememberSaveable { mutableStateOf<String?>(null) }
    var exported by remember { mutableStateOf<ExportResult?>(null) }
    suspend fun refresh() { invoices=actions.invoices(); batches=actions.batches(); accounts=actions.accounts() }
    fun run(block:suspend ()->Unit) { if(busy) return; busy=true; error=null; scope.launch { try { block() } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { error=e.message ?: "Operation failed" } finally { busy=false } } }
    LaunchedEffect(actions) { run { refresh() } }
    val provider = platform?.receiptAi
    var aiConfigured by remember(provider) { mutableStateOf<Boolean?>(if (provider == null) false else null) }
    LaunchedEffect(provider, pendingId, tab) {
        aiConfigured = provider?.configured() ?: false
    }

    fun openReader(ref: DocumentRef) {
        pendingId = ref.id
        freshRead = ref.id
        readError = null
        offlineResult = null
        aiResult = false
    }

    fun readReceipt(ref: DocumentRef, online: Boolean) {
        if (busy) return
        busy = true
        readError = null
        readProgress = if (online) "Preparing receipt images…" else "Reading offline…"
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val extraction = if (online) requireNotNull(provider).read(ref) { image ->
                    readProgress = "Reading receipt images through section $image…"
                } else offlineResult?.takeIf { it.first == ref }?.second ?: actions.extract(ref).also {
                    offlineResult = ref to it
                }
                val previous = imported?.takeIf { it.first == ref }?.second
                val comparison = if (previous != null && aiResult != online) readingDifferences(previous, extraction) else emptyList()
                imported = ref to extraction.copy(warnings = (comparison + extraction.warnings).distinct())
                aiResult = online
                reviewRevision++
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                readError = failure.message ?: "Could not read the receipt. Try again or choose offline."
            } finally {
                busy = false
                readJob = null
            }
        }
        readJob = job
        job.start()
    }

    LaunchedEffect(freshRead, aiConfigured, busy) {
        val ref = freshRead
        val configured = aiConfigured
        if (ref != null && configured != null && !busy) {
            freshRead = null
            when {
                !configured || provider?.preference() == ReceiptReadPreference.OFFLINE -> readReceipt(DocumentRef(ref), false)
                provider?.preference() == ReceiptReadPreference.AI -> readReceipt(DocumentRef(ref), true)
            }
        }
    }
    // Persist the selection across rotation; resolve only the recorded batch export on return.
    var downloadBatch by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadKind by rememberSaveable { mutableStateOf(ExportFileKind.ZIP.name) }
    var downloadIndex by rememberSaveable { mutableIntStateOf(0) }
    var savedNotice by remember { mutableStateOf(false) }
    fun receiveDestination(uri: android.net.Uri?) {
        val requestedBatch = downloadBatch
        val kind = ExportFileKind.valueOf(downloadKind)
        val index = downloadIndex
        downloadBatch = null
        if (uri != null && requestedBatch != null && platform != null) scope.launch {
            while (busy) kotlinx.coroutines.delay(50)
            run {
                val result = actions.recordedExport(requestedBatch) ?: kotlin.error("Export no longer available")
                platform.saveExport(result, kind, index, uri)
                savedNotice = true
            }
        }
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip"), ::receiveDestination)
    val workbookPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"), ::receiveDestination)
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), ::receiveDestination)
    fun chooseDownload(id: String, name: String, kind: ExportFileKind, index: Int = 0, count: Int = 1) {
        if (busy || downloadBatch != null) return
        savedNotice = false
        downloadBatch = id
        downloadKind = kind.name
        downloadIndex = index
        val stem = ExportNames.stem(name)
        try {
            when (kind) {
                ExportFileKind.ZIP -> zipPicker.launch("$stem.zip")
                ExportFileKind.WORKBOOK -> workbookPicker.launch(ExportNames.workbook(name, index, count))
                ExportFileKind.SUPPORTING_PDF -> pdfPicker.launch(ExportNames.pdf(name, index, count))
            }
        } catch (_: Exception) {
            downloadBatch = null
            error = "Could not open the file picker"
        }
    }
    suspend fun importUri(uri: android.net.Uri, mime: String) {
        val ref=withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { actions.importDocument(mime,it) } ?: kotlin.error("Cannot open document") }
        openReader(ref)
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            while(busy) kotlinx.coroutines.delay(50)
            run { importUri(uri, context.contentResolver.getType(uri) ?: kotlin.error("Unknown document type")) }
        }
    }
    var captureUri by rememberSaveable { mutableStateOf<String?>(null) }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri=captureUri?.let(android.net.Uri::parse)
        captureUri=null
        if(uri!=null && platform!=null) {
            scope.launch {
                // Activity results can arrive while initial refresh is running. Do not drop them.
                while(busy) kotlinx.coroutines.delay(50)
                run { try { if(success) importUri(uri,"image/jpeg") } finally { platform.releaseCapture(uri) } }
            }
        }
    }
    fun chooseImport() {
        if (!busy && captureUri == null) picker.launch(arrayOf("application/pdf", "image/*"))
    }
    fun scanReceipt() {
        if (platform == null || captureUri != null) return
        run {
            val uri = platform.createCapture()
            captureUri = uri.toString()
            try {
                camera.launch(uri)
            } catch (failure: Exception) {
                captureUri = null
                platform.releaseCapture(uri)
                throw failure
            }
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanReceipt() else error = "Camera permission was denied. You can still import an image or PDF."
    }
    val longCapture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) platform?.longReceiptResult(result.data)?.let { ref ->
            openReader(ref)
        }
    }
    var captureMenu by rememberSaveable { mutableStateOf(false) }
    if (captureMenu) AlertDialog(
        onDismissRequest = { captureMenu = false },
        title = { Text("Add receipt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile("Standard camera", true, {
                    captureMenu = false
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) scanReceipt()
                    else cameraPermission.launch(Manifest.permission.CAMERA)
                }, Modifier.fillMaxWidth())
                platform?.longReceiptIntent()?.let { intent ->
                    ActionTile("Long receipt", true, {
                        captureMenu = false
                        longCapture.launch(intent)
                    }, Modifier.fillMaxWidth())
                }
                ActionTile("Import image or PDF", true, { captureMenu = false; chooseImport() }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { captureMenu = false }) { Text("Cancel") } }
    )
    fun createDraft(kind: BatchKind, onCreated: (Batch) -> Unit) = run {
        val draft = actions.createBatch(kind)
        batches = batches + draft
        onCreated(draft)
    }
    var draftDialog by rememberSaveable { mutableStateOf(false) }
    if (draftDialog) {
        AlertDialog(
            onDismissRequest = { draftDialog = false },
            title = { Text("Choose claim type") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BatchKind.entries.forEach { kind ->
                        ActionTile(kind.label(), !busy, {
                            draftDialog = false
                            createDraft(kind) { draft -> tab = "Claims"; batchId = draft.id; exported = null }
                        }, Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { draftDialog = false }) { Text("Cancel") } }
        )
    }
    var receiptQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var receiptStatus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ReceiptStatus.ALL.name) }
    val active=batches.firstOrNull { it.id==batchId }
    LaunchedEffect(active?.id, active?.state) {
        val batch = active
        if (batch != null && batch.state != BatchState.DRAFT) {
            try { exported = actions.recordedExport(batch.id) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { error = "Could not load recorded export" }
        } else exported = null
    }
    val allocations = remember(invoices, batches) { receiptAllocations(invoices, batches) }
    val names = remember(batches) { batchNames(batches) }
    var exportNameDialog by rememberSaveable { mutableStateOf(false) }
    var exportNameInput by rememberSaveable { mutableStateOf("") }
    var discardDialog by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<Pair<String, suspend ()->Unit>?>(null) }
    fun confirm(message:String, operation:suspend ()->Unit) { confirmation=message to operation }
    var actionBatchId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameBatchId by rememberSaveable { mutableStateOf<String?>(null) }
    var claimName by rememberSaveable { mutableStateOf("") }
    fun openRename(batch: Batch) {
        claimName = names.getValue(batch.id)
        renameBatchId = batch.id
    }
    batches.firstOrNull { it.id == actionBatchId }?.let { batch ->
        AlertDialog(onDismissRequest = { actionBatchId = null }, title = { Text(names.getValue(batch.id)) },
            text = {
                Column {
                    TextButton(enabled = !busy, onClick = { actionBatchId = null; openRename(batch) }) { Text("Rename") }
                    if (batch.state == BatchState.EXPORTED) TextButton(enabled = !busy, onClick = {
                        actionBatchId = null
                        confirm("Return this claim to draft? You will need to export it again.") {
                            actions.transition(batch.id, BatchState.DRAFT); refresh()
                        }
                    }) { Text("Return to draft") }
                    if (batch.state == BatchState.DRAFT) TextButton(enabled = !busy, onClick = {
                        actionBatchId = null
                        confirm("Delete this draft? Its receipts remain available and its allocations are released.") {
                            actions.deleteDraft(batch.id); refresh()
                        }
                    }) { Text("Delete draft") }
                }
            }, confirmButton = { TextButton(onClick = { actionBatchId = null }) { Text("Close") } })
    }
    batches.firstOrNull { it.id == renameBatchId }?.let { batch ->
        AlertDialog(onDismissRequest = { renameBatchId = null }, title = { Text("Rename claim") },
            text = { Column {
                OutlinedTextField(value = claimName, onValueChange = { claimName = it.take(100) },
                    label = { Text("Claim name") }, singleLine = true)
                Text("Used for the claim and its exported files.")
            } },
            confirmButton = { TextButton(enabled = !busy && claimName.isNotBlank() && claimName.none(Char::isISOControl), onClick = {
                val name = claimName.trim(); renameBatchId = null
                run { actions.renameBatch(batch.id, name); refresh()
                    if (batchId == batch.id) exported = actions.recordedExport(batch.id)
                }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renameBatchId = null }) { Text("Cancel") } })
    }
    confirmation?.let { (message, operation) ->
        AlertDialog(onDismissRequest={confirmation=null},title={Text("Confirm change")},text={Text(message)},confirmButton={TextButton(enabled=!busy,onClick={confirmation=null; run(operation)}){Text("Confirm")}},dismissButton={TextButton(onClick={confirmation=null}){Text("Cancel")}})
    }
    BackHandler(enabled=pendingId!=null || selected!=null || batchId!=null || tab!="Home") {
        if (!busy) when {
            selected != null && allocations.getValue(selected.id).remaining == 0L -> selectedId = null
            pendingId != null || selected != null -> discardDialog = true
            batchId != null -> { batchId = null; exported = null }
            else -> tab = "Home"
        }
    }
    if(discardDialog) AlertDialog(onDismissRequest={discardDialog=false},title={Text("Discard unsaved edits?")},text={Text("The original imported document is not deleted.")},confirmButton={TextButton(onClick={imported=null; pendingId=null; freshRead=null; readError=null; selectedId=null; discardDialog=false}){Text("Discard")}},dismissButton={TextButton(onClick={discardDialog=false}){Text("Keep editing")}})

    val canNavigate = !busy && captureUri == null && pendingId == null && selectedId == null
    Scaffold(bottomBar = {
        NavigationBar {
            val destinations = listOf("Home" to "Dashboard", "Invoices" to "Receipts", "Claims" to "Claims", "Settings" to "Settings")
            destinations.forEach { (destination, label) ->
                NavigationBarItem(
                    selected = tab == destination,
                    enabled = canNavigate,
                    onClick = { tab = destination; batchId = null; exported = null },
                    icon = { ClaimlyNavIcon(destination) },
                    label = { Text(label) }
                )
            }
        }
    }) { padding ->
        val screen = pendingId ?: selectedId ?: batchId ?: tab
        key(screen) {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                ClaimlyBrandHeader()
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(savedNotice) Text("Export saved to device")
                error?.let { Text(it,color=MaterialTheme.colorScheme.error); OutlinedButton(onClick={run { refresh() }},enabled=!busy){Text("Refresh")} }
                pendingId?.let { id ->
                    val ref = DocumentRef(id)
                    readError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (imported == null || aiConfigured == true || readJob != null) {
                        ReceiptReadOptions(aiConfigured == true, readJob != null, readProgress,
                            imported != null, aiResult, { readReceipt(ref, true) }, { readReceipt(ref, false) },
                            { readJob?.cancel() }, { pendingId = null; freshRead = null; readError = null })
                    }
                }
                if(imported!=null) {
                    val (ref, extraction)=imported!!
                    key(reviewRevision) { InvoiceReview(actions, ref, extraction, busy, onCancel = { discardDialog = true }) { invoice, items, allocate ->
                        run {
                            actions.saveReviewedInvoice(invoice, items)
                            invoices = invoices + invoice
                            imported = null
                            pendingId = null
                            tab = "Invoices"
                            if (allocate) selectedId = invoice.id
                        }
                    } }
                } else if (pendingId != null) {
                    // Keep the reader visible until it finishes or the owner closes the receipt.
                } else if (selected != null) {
                    ExpenseEditor(
                        actions, selected, allocations.getValue(selected.id).remaining, batches, names, accounts,
                        busy, vehiclePercent, ::createDraft, onCancel = {
                            if (allocations.getValue(selected.id).remaining == 0L) selectedId = null
                            else discardDialog = true
                        }
                    ) { draftId, expense ->
                        run {
                            actions.saveExpense(draftId, expense)
                            selectedId = null
                            tab = "Claims"
                            batchId = draftId
                            refresh()
                        }
                    }
                } else if(active!=null) {
                    Panel(names.getValue(active.id)) {
                        StatusLabel(active.state.label())
                        Text(active.amountSummary())
                        TextButton(enabled = !busy && downloadBatch == null, onClick = { openRename(active) }) { Text("Rename claim") }
                    }
                    BatchSummary(active)
                    active.expenses.forEach { expense ->
                        Panel(expense.description) {
                            Text(money(expense.grossCents))
                            if (active.state == BatchState.DRAFT) {
                                OutlinedButton(enabled = !busy, onClick = {
                                    confirm("Remove this expense from the batch? The original invoice remains available.") {
                                        actions.removeExpense(active.id, expense.id)
                                        refresh()
                                    }
                                }) { Text("Remove expense") }
                            }
                        }
                    }
                    if (active.state == BatchState.DRAFT) {
                        PrimaryAction("Export claim", !busy && active.expenses.isNotEmpty()) {
                            exportNameInput = names.getValue(active.id)
                            exportNameDialog = true
                        }
                        if (exportNameDialog) AlertDialog(
                            onDismissRequest = { exportNameDialog = false },
                            title = { Text("Name your claim") },
                            text = {
                                Column {
                                    OutlinedTextField(value = exportNameInput,
                                        onValueChange = { exportNameInput = it.take(100) },
                                        label = { Text("Claim name") }, singleLine = true)
                                    Text("Used for the spreadsheet, supporting PDF and ZIP.")
                                }
                            },
                            confirmButton = {
                                TextButton(enabled = exportNameInput.isNotBlank() && exportNameInput.none(Char::isISOControl), onClick = {
                                    val name = exportNameInput.trim()
                                    exportNameDialog = false
                                    run { exported = actions.exportNamed(active.id, name); refresh() }
                                }) { Text("Export") }
                            },
                            dismissButton = { TextButton(onClick = { exportNameDialog = false }) { Text("Cancel") } }
                        )

                    }
                    val target = when (active.state) {
                        BatchState.EXPORTED -> BatchState.SUBMITTED
                        BatchState.SUBMITTED -> BatchState.PAID
                        else -> null
                    }
                    if (target != null) {
                        PrimaryAction("Mark ${target.name.lowercase()}", !busy) {
                            confirm("Mark this claim ${target.name.lowercase()}?") {
                                actions.transition(active.id, target)
                                refresh()
                            }
                        }
                    }
                    if (active.state == BatchState.EXPORTED) {
                        OutlinedButton(enabled = !busy, onClick = {
                            confirm("Return this claim to draft? Review and export it again before submission.") {
                                actions.transition(active.id, BatchState.DRAFT)
                                exported = null
                                refresh()
                            }
                        }) { Text("Return to draft") }
                    }
                    exported?.let { result ->
                        Panel("Export files") {
                            var renameOpen by rememberSaveable(active.id) { mutableStateOf(false) }
                            var renameInput by rememberSaveable(active.id) { mutableStateOf("") }
                            OutlinedButton(enabled = !busy && downloadBatch == null, onClick = {
                                renameInput = result.name ?: names.getValue(active.id)
                                renameOpen = true
                            }) { Text("Rename export files") }
                            if (renameOpen) AlertDialog(
                                onDismissRequest = { renameOpen = false },
                                title = { Text("Rename claim export") },
                                text = {
                                    Column {
                                        OutlinedTextField(value = renameInput,
                                            onValueChange = { renameInput = it.take(100) },
                                            label = { Text("Claim name") }, singleLine = true)
                                        Text("Only filenames change. Claim amounts and status stay the same.")
                                        if (renameInput.isNotBlank()) {
                                            Text(ExportNames.workbook(renameInput, 0, result.workbooks.size))
                                            Text(ExportNames.pdf(renameInput, 0, result.supportingPdfs.size))
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(enabled = !busy && renameInput.isNotBlank() && renameInput.none(Char::isISOControl), onClick = {
                                        val name = renameInput.trim()
                                        renameOpen = false
                                        run { exported = actions.renameExport(active.id, name); refresh() }
                                    }) { Text("Save name") }
                                },
                                dismissButton = { TextButton(onClick = { renameOpen = false }) { Text("Cancel") } }
                            )
                            result.name?.let { Text(it) }
                            Text("${result.workbooks.size} workbook(s) · ${result.supportingPdfs.size} PDF(s)")
                            if (platform != null) {
                                PrimaryAction("Save to device (ZIP)", !busy && downloadBatch == null) {
                                    chooseDownload(active.id, result.name ?: names.getValue(active.id), ExportFileKind.ZIP)
                                }
                                result.workbooks.indices.forEach { index ->
                                    OutlinedButton(enabled = !busy && downloadBatch == null, onClick = {
                                        chooseDownload(active.id, result.name ?: names.getValue(active.id), ExportFileKind.WORKBOOK, index, result.workbooks.size)
                                    }) { Text("Save spreadsheet ${index + 1}") }
                                    OutlinedButton(enabled = !busy && downloadBatch == null, onClick = {
                                        chooseDownload(active.id, result.name ?: names.getValue(active.id), ExportFileKind.SUPPORTING_PDF, index, result.supportingPdfs.size)
                                    }) { Text("Save supporting PDF ${index + 1}") }
                                }
                                OutlinedButton(enabled = !busy, onClick = { run { platform.shareExport(result) } }) {
                                    Text("Share export")
                                }
                            } else Text("Sharing requires integration.")
                        }
                    }
                    TextButton(enabled = !busy, onClick = { batchId = null; exported = null }) { Text("Back to claims") }
                } else when(tab) {
                    "Home" -> ClaimlyDashboard(
                        invoices, batches, busy || captureUri != null, ::chooseImport,
                        if (platform != null) ({ captureMenu = true }) else null, { draftDialog = true },
                        { kind ->
                            tab = "Claims"
                            batchId = batches.lastOrNull { it.kind == kind && it.state == BatchState.DRAFT }?.id
                        }, { tab = "Claims" }
                    )
                    "Invoices" -> ReceiptList(
                        invoices, allocations, receiptQuery, ReceiptStatus.valueOf(receiptStatus),
                        busy || captureUri != null, { receiptQuery = it }, { receiptStatus = it.name }, ::chooseImport,
                        if (platform != null) ({ captureMenu = true }) else null, { selectedId = it.id }
                    )
                    "Claims" -> ClaimsList(batches, names, busy, { draftDialog = true }, { actionBatchId = it.id }) {
                        batchId = it.id
                        exported = null
                    }
                    "Settings" -> {
                        Text("Settings", style = MaterialTheme.typography.headlineSmall)
                        onSettings?.let { open ->
                            Panel("Privacy and templates") {
                                ActionTile("Private settings and templates", !busy, open, Modifier.fillMaxWidth())
                            }
                        }
                        onUpdates?.let { open ->
                            Panel("App updates") {
                                ActionTile("Claimly updates", !busy, open, Modifier.fillMaxWidth())
                            }
                        }
                        Panel("Reimbursement accounts") {
                            accounts.forEach { Text(it) }
                            var name by rememberSaveable { mutableStateOf("") }
                            Field("New account", name, { name = it })
                            PrimaryAction("Add account", !busy && name.isNotBlank()) {
                                run { actions.addAccount(name.trim()); name = ""; refresh() }
                            }
                        }
                        platform?.receiptAi?.let { AiSettings(it) }
                    }
                }
            }
        }
    }
}

@Composable internal fun Field(label: String, value: String, change: (String) -> Unit, enabled: Boolean = true) {
    OutlinedTextField(value, change, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = enabled)
}
@Composable
private fun InvoiceReview(
    actions: ClaimActions,
    ref: DocumentRef,
    extraction: Extraction,
    busy: Boolean,
    onCancel: () -> Unit,
    onSave: (Invoice, List<ReviewedReceiptItem>, Boolean) -> Unit
) {
    var merchant by rememberSaveable(ref.id) { mutableStateOf(extraction.merchants.firstOrNull()?.value.orEmpty()) }
    var date by rememberSaveable(ref.id) { mutableStateOf(extraction.dates.map { it.value }.distinct().singleOrNull().orEmpty()) }
    var gross by rememberSaveable(ref.id) { mutableStateOf(extraction.totals.map { it.value }.distinct().singleOrNull()?.let(::decimal).orEmpty()) }
    var gst by rememberSaveable(ref.id) { mutableStateOf(extraction.taxes.map { it.value }.distinct().singleOrNull()?.let(::decimal).orEmpty()) }
    var showPreview by rememberSaveable(ref.id) { mutableStateOf(false) }
    var abn by rememberSaveable(ref.id) { mutableStateOf(extraction.details.abn.orEmpty()) }
    var number by rememberSaveable(ref.id) { mutableStateOf(extraction.details.number.orEmpty()) }
    var subtotal by rememberSaveable(ref.id) { mutableStateOf(extraction.details.subtotalCents?.let(::decimal).orEmpty()) }
    var payment by rememberSaveable(ref.id) { mutableStateOf(extraction.details.paymentMethod.orEmpty()) }
    var showDetails by rememberSaveable(ref.id) { mutableStateOf(false) }
    val itemSaver = listSaver<List<ReviewLine>, String>(
        save = { lines -> lines.flatMap { listOf(it.id, it.description, it.gross, it.gst, it.quantity, it.unitPrice, it.adjustment.toString(), it.suggestion.orEmpty(), it.included.toString()) } },
        restore = { values -> values.chunked(9).map { ReviewLine(it[0], it[1], it[2], it[3], it[4], it[5], it[6].toBoolean(), it[7].ifBlank { null }, it[8].toBoolean()) } }
    )
    var items by rememberSaveable(ref.id, stateSaver = itemSaver) {
        mutableStateOf(extraction.items.take(MAX_REVIEW_LINES).map { item ->
            ReviewLine(item.id, item.description.take(240), if (item.amountUncertain) "" else decimal(item.grossCents),
                item.gstCents?.let(::decimal).orEmpty(), item.quantity.orEmpty(), item.unitPrice.orEmpty(), item.adjustment,
                listOfNotNull(item.suggestedKind?.name?.lowercase(), item.suggestedAccount).joinToString(" · ").ifBlank { null }, true)
        })
    }
    var saveItems by rememberSaveable(ref.id) { mutableStateOf(true) }
    Text("Review receipt", style = MaterialTheme.typography.headlineSmall)
    Panel("Original receipt") {
        OutlinedButton(onClick = { showPreview = !showPreview }) { Text(if (showPreview) "Hide original" else "View original") }
        if (showPreview) DocumentPreview(actions, ref)
        extraction.warnings.forEach { Text(it) }
    }
    Panel("Receipt details") {
        Field("Merchant", merchant, { merchant = it })
        CandidateChoices("Merchant alternatives", extraction.merchants.map { it.value }, merchant, { merchant = it })
        Field("Date (YYYY-MM-DD)", date, { date = it })
        CandidateChoices("Date alternatives", extraction.dates.map { it.value }, date, { date = it })
    }
    Panel("Amounts") {
        Field("Total (AUD)", gross, { gross = it })
        CandidateChoices("Total alternatives", extraction.totals.map { decimal(it.value) }, gross, { gross = it })
        Field("GST (AUD)", gst, { gst = it })
        CandidateChoices("GST alternatives", extraction.taxes.map { decimal(it.value) }, gst, { gst = it })
        Text("Leave GST blank if unknown.", style = MaterialTheme.typography.bodySmall)
    }
    Panel("Transaction details") {
        OutlinedButton(onClick = { showDetails = !showDetails }) { Text(if (showDetails) "Hide details" else "Edit details") }
        if (showDetails) {
            Field("ABN", abn, { abn = it.take(20) })
            Field("Receipt or invoice number", number, { number = it.take(80) })
            Field("Subtotal (AUD)", subtotal, { subtotal = it })
            Text("Payment method")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("", "eftpos", "visa", "mastercard", "amex", "credit card", "debit card", "cash", "paypal").forEach { method ->
                    FilterChip(selected = payment == method, onClick = { payment = method }, label = { Text(method.ifBlank { "Unknown" }) })
                }
            }
        } else {
            listOfNotNull(
                abn.takeIf { it.isNotBlank() }?.let { "ABN $it" },
                number.takeIf { it.isNotBlank() }?.let { "Receipt $it" },
                signedCents(subtotal)?.let { "Subtotal ${money(it)}" },
                payment.takeIf { it.isNotBlank() }
            ).forEach { Text(it) }
        }
    }
    ReviewItems(items, saveItems, { saveItems = it }, { items = it }, extraction.items.size > MAX_REVIEW_LINES)
    val selectedLines = if (saveItems) items.filter { it.included } else emptyList()
    val reviewed = selectedLines.mapNotNull(ReviewLine::reviewed)
    val issues = invoiceIssues(merchant, date, gross, gst).toMutableList()
    val cleanAbn = abn.filterNot { it == ' ' }
    if (cleanAbn.isNotBlank() && !cleanAbn.matches(Regex("[0-9]{11}"))) issues.add("Enter an 11-digit ABN or leave it blank.")
    if (subtotal.isNotBlank() && signedCents(subtotal) == null) issues.add("Check the subtotal format.")
    if (reviewed.size != selectedLines.size) issues.add("Correct or deselect incomplete receipt items.")
    val sum = reviewed.fold(java.math.BigInteger.ZERO) { value, item -> value + item.grossCents.toBigInteger() }
    cents(gross)?.let { if (sum > it.toBigInteger()) issues.add("Selected lines exceed the receipt total. Review discounts or deselect uncertain items.") }
    cents(gst)?.let { totalGst ->
        if (reviewed.fold(java.math.BigInteger.ZERO) { value, item -> value + (item.gstCents ?: 0).toBigInteger() } > totalGst.toBigInteger()) {
            issues.add("Selected item GST exceeds receipt GST.")
        }
    }
    ValidationMessages(issues)
    val canSave = !busy && issues.isEmpty()
    fun save(allocate: Boolean) {
        val details = ReceiptDetails(cleanAbn.ifBlank { null }, number.trim().ifBlank { null }, signedCents(subtotal), payment.ifBlank { null })
        onSave(Invoice(id(), ref, merchant.trim(), date, requireNotNull(cents(gross)), cents(gst), details), reviewed, allocate)
    }
    PrimaryAction("Save and allocate", canSave) { save(true) }
    OutlinedButton(onClick = { save(false) }, enabled = canSave, modifier = Modifier.fillMaxWidth()) { Text("Save receipt") }
    TextButton(enabled = !busy, onClick = onCancel) { Text("Cancel review") }
}

@Composable private fun CandidateChoices(label:String,values:List<String>,selected:String,onSelect:(String)->Unit) {
    val options=values.distinct()
    if(options.size>1) {
        Text(label,style=MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            options.forEach { value -> FilterChip(selected=value==selected,onClick={onSelect(value)},label={Text(value)}) }
        }
    }
}

@Composable internal fun ValidationMessages(issues:List<String>) {
    issues.forEach { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall) }
}

internal fun readingDifferences(previous: Extraction, current: Extraction): List<String> = buildList {
    fun <T> differs(left: List<Candidate<T>>, right: List<Candidate<T>>): Boolean {
        val before = left.map { it.value }.distinct().singleOrNull()
        val after = right.map { it.value }.distinct().singleOrNull()
        return before != null && after != null && before != after
    }
    if (differs(previous.totals, current.totals)) add("AI and offline totals differ. Check the printed total.")
    if (differs(previous.taxes, current.taxes)) add("AI and offline GST values differ. Check the receipt.")
    if (differs(previous.dates, current.dates)) add("AI and offline dates differ. Check the receipt.")
    if (previous.items.size != current.items.size) add("AI and offline found ${minOf(previous.items.size, current.items.size)} and ${maxOf(previous.items.size, current.items.size)} line items. Check for missing or repeated lines.")
}
