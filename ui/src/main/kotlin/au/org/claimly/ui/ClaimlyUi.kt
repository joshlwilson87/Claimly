package au.org.claimly.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import java.util.UUID
import java.time.LocalDate

private fun id() = UUID.randomUUID().toString()

@Composable
fun ClaimlyApp(actions: ClaimActions, platform: ClaimlyPlatform? = null, vehiclePercent: String? = null, onSettings: (() -> Unit)? = null) {
    ClaimlyTheme {
        ClaimlyHome(actions, platform, vehiclePercent, onSettings)
    }
}

@Composable
private fun ClaimlyHome(
    actions: ClaimActions,
    platform: ClaimlyPlatform?,
    vehiclePercent: String?,
    onSettings: (() -> Unit)?
) {
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    var invoices by remember { mutableStateOf(emptyList<Invoice>()) }
    var batches by remember { mutableStateOf(emptyList<Batch>()) }
    var accounts by remember { mutableStateOf(emptyList<String>()) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Home") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingExtraction by remember { mutableStateOf<DocumentRef?>(null) }
    var imported by remember { mutableStateOf<Pair<DocumentRef,Extraction>?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = invoices.firstOrNull { it.id == selectedId }
    var batchId by rememberSaveable { mutableStateOf<String?>(null) }
    var exported by remember { mutableStateOf<ExportResult?>(null) }
    suspend fun refresh() { invoices=actions.invoices(); batches=actions.batches(); accounts=actions.accounts() }
    fun run(block:suspend ()->Unit) { if(busy) return; busy=true; error=null; scope.launch { try { block() } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(e:Exception) { error=e.message ?: "Operation failed" } finally { busy=false } } }
    LaunchedEffect(actions) { run { refresh() } }
    suspend fun importUri(uri: android.net.Uri, mime: String) {
        val ref=withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { actions.importDocument(mime,it) } ?: kotlin.error("Cannot open document") }
        pendingExtraction=ref
        imported=ref to actions.extract(ref)
        pendingExtraction=null
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            while(busy) kotlinx.coroutines.delay(50)
            run { importUri(uri, context.contentResolver.getType(uri) ?: kotlin.error("Unknown document type")) }
        }
    }
    var captureUri by rememberSaveable { mutableStateOf<String?>(null) }
    var importMenu by remember { mutableStateOf(false) }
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
    fun chooseImport() { if(busy || captureUri!=null) return; if(platform==null) picker.launch(arrayOf("application/pdf","image/*")) else importMenu=true }
    if(importMenu) AlertDialog(onDismissRequest={importMenu=false},title={Text("Add receipt")},text={Column {
        TextButton(onClick={importMenu=false; picker.launch(arrayOf("application/pdf","image/*"))}) {Text("Choose image or PDF")}
        TextButton(onClick={importMenu=false; run {
            val uri=platform!!.createCapture(); captureUri=uri.toString()
            try { camera.launch(uri) } catch(e:Exception) { captureUri=null; platform.releaseCapture(uri); throw e }
        }}) {Text("Take photo")}
    }},confirmButton={TextButton(onClick={importMenu=false}){Text("Cancel")}})
    var receiptQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var receiptStatus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ReceiptStatus.ALL.name) }
    val active=batches.firstOrNull { it.id==batchId }
    var discardDialog by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<Pair<String, suspend ()->Unit>?>(null) }
    fun confirm(message:String, operation:suspend ()->Unit) { confirmation=message to operation }
    confirmation?.let { (message, operation) ->
        AlertDialog(onDismissRequest={confirmation=null},title={Text("Confirm change")},text={Text(message)},confirmButton={TextButton(enabled=!busy,onClick={confirmation=null; run(operation)}){Text("Confirm")}},dismissButton={TextButton(onClick={confirmation=null}){Text("Cancel")}})
    }
    BackHandler(enabled=imported!=null || selected!=null || batchId!=null || tab!="Home") {
        if(!busy) when { imported!=null || selected!=null -> discardDialog=true; batchId!=null -> {batchId=null; exported=null}; else -> tab="Home" }
    }
    if(discardDialog) AlertDialog(onDismissRequest={discardDialog=false},title={Text("Discard unsaved edits?")},text={Text("The original imported document is not deleted.")},confirmButton={TextButton(onClick={imported=null; selectedId=null; discardDialog=false}){Text("Discard")}},dismissButton={TextButton(onClick={discardDialog=false}){Text("Keep editing")}})

    Scaffold(bottomBar={ NavigationBar { listOf("Home","Invoices","Claims","Settings").forEach { name -> NavigationBarItem(selected=tab==name,onClick={if(!busy && captureUri==null && imported==null && selectedId==null){tab=name; batchId=null; exported=null}},icon={ClaimlyNavIcon(name)},label={Text(when(name){"Home"->"Dashboard"; "Invoices"->"Receipts"; else->name})}) } } }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            ClaimlyBrandHeader()
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it,color=MaterialTheme.colorScheme.error); OutlinedButton(onClick={run { refresh() }},enabled=!busy){Text("Refresh")} }
            if(pendingExtraction!=null && imported==null && !busy) {
                Button(onClick={run { val ref=pendingExtraction!!; imported=ref to actions.extract(ref); pendingExtraction=null }}) {Text("Retry extraction")}
                TextButton(onClick={pendingExtraction=null}) {Text("Dismiss failed extraction")}
            }
            if(imported!=null) {
                val (ref, extraction)=imported!!
                InvoiceReview(actions,ref,extraction,busy,onCancel={discardDialog=true},onSave={ invoice -> run { actions.saveInvoice(invoice); imported=null; refresh(); tab="Invoices" } })
            } else if(selected!=null) {
                ExpenseEditor(actions,selected!!,batches,batches.filter { it.state==BatchState.DRAFT },accounts,busy,vehiclePercent,onCancel={discardDialog=true},onSave={ b,e -> run { actions.saveExpense(b,e); selectedId=null; refresh(); tab="Claims"; batchId=b } })
            } else if(active!=null) {
                Text("${active.kind} · ${active.state}",style=MaterialTheme.typography.headlineSmall)
                BatchSummary(active)
                active.expenses.forEach { e -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(e.description); Text(money(e.grossCents)); if(active.state==BatchState.DRAFT) TextButton(enabled=!busy,onClick={confirm("Remove this expense from the batch? The original invoice remains available.") { actions.removeExpense(active.id,e.id); refresh() }}) {Text("Remove expense")} } } }
                if(active.state==BatchState.DRAFT) Button(enabled=!busy && active.expenses.isNotEmpty(),onClick={run { exported=actions.export(active.id); refresh() }}) {Text("Export claim")}
                val target=when(active.state){BatchState.EXPORTED->BatchState.SUBMITTED; BatchState.SUBMITTED->BatchState.PAID; else->null}
                if(target!=null) Button(enabled=!busy,onClick={confirm("Mark this claim ${target.name.lowercase()}?") { actions.transition(active.id,target); refresh() }}) {Text("Mark ${target.name.lowercase()}")}
                if(active.state==BatchState.EXPORTED) OutlinedButton(enabled=!busy,onClick={confirm("Return this claim to draft? Review and export it again before submission.") { actions.transition(active.id,BatchState.DRAFT); exported=null; refresh() }}) {Text("Return to draft")}
                exported?.let { Text("Export created: ${it.workbooks.size} workbook(s), ${it.supportingPdfs.size} PDF(s)." ); if(platform!=null) OutlinedButton(enabled=!busy,onClick={run { platform.shareExport(it) }}) {Text("Share export")} else Text("Sharing requires integration.") }
                TextButton(enabled=!busy,onClick={batchId=null; exported=null}) {Text("Back to claims")}
            } else when(tab) {
                "Home" -> ClaimlyDashboard(invoices,batches,busy,onImport={chooseImport()},onKind={kind -> tab="Claims"; batchId=batches.firstOrNull { it.kind==kind && it.state==BatchState.DRAFT }?.id},onClaims={tab="Claims"})
                "Invoices" -> {
                    Button(enabled=!busy,onClick={chooseImport()}) {Text("Import invoice")}
                    Field("Search merchant, date or amount",receiptQuery,{receiptQuery=it})
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        ReceiptStatus.values().forEach { status -> FilterChip(selected=receiptStatus==status.name,onClick={receiptStatus=status.name},label={Text(status.name.lowercase().replaceFirstChar { it.uppercase() })}) }
                    }
                    val visible=filterReceipts(invoices,batches,receiptQuery,ReceiptStatus.valueOf(receiptStatus))
                    Text("${visible.size} of ${invoices.size} receipts")
                    if(visible.isEmpty()) Text(if(invoices.isEmpty()) "No invoices yet." else "No matching receipts.")
                    visible.forEach { invoice -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(invoice.merchant,style=MaterialTheme.typography.titleMedium); Text("${invoice.date} · ${money(invoice.grossCents)}"); TextButton(enabled=!busy,onClick={selectedId=invoice.id}) {Text("Allocate to claim")} } } }
                }
                "Claims" -> { BatchKind.values().forEach { kind -> OutlinedButton(enabled=!busy,onClick={run { val b=actions.createBatch(kind); refresh(); batchId=b.id }}) {Text("New ${kind.name.lowercase()} batch")} }; if(batches.isEmpty()) Text("No claims yet."); batches.forEach { b -> Card(Modifier.fillMaxWidth().clickable(enabled=!busy) {batchId=b.id; exported=null}) { Column(Modifier.padding(16.dp)) {Text("${b.kind} · ${b.state}"); Text("${b.expenses.size} expenses · ${money(b.expenses.sumOf {it.grossCents})}")} } } }
                "Settings" -> { onSettings?.let { open -> OutlinedButton(enabled=!busy,onClick=open) { Text("Private settings and templates") } }; Text("Reimbursement accounts",style=MaterialTheme.typography.titleLarge); accounts.forEach {Text(it)}; var name by remember {mutableStateOf("")}; Field("New account",name,{name=it}); Button(enabled=!busy && name.isNotBlank(),onClick={run {actions.addAccount(name.trim()); name=""; refresh()}}){Text("Add account")}; Text("Reports, reminders and backup require additional shared interfaces.") }
            }
        }
    }
}

@Composable private fun Field(label:String,value:String,change:(String)->Unit) { OutlinedTextField(value,change,label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=true) }
@Composable private fun InvoiceReview(actions:ClaimActions,ref:DocumentRef,x:Extraction,busy:Boolean,onCancel:()->Unit,onSave:(Invoice)->Unit) {
    var merchant by rememberSaveable(ref.id) {mutableStateOf(x.merchants.firstOrNull()?.value.orEmpty())}
    var date by rememberSaveable(ref.id) {mutableStateOf(x.dates.firstOrNull()?.value.orEmpty())}
    var gross by rememberSaveable(ref.id) {mutableStateOf(x.totals.firstOrNull()?.value?.let(::decimal).orEmpty())}
    var gst by rememberSaveable(ref.id) {mutableStateOf(x.taxes.firstOrNull()?.value?.let(::decimal).orEmpty())}
    Text("Review invoice",style=MaterialTheme.typography.headlineSmall); Text("Check extracted values against the original. Blank GST means unknown.")
    var showPreview by remember(ref) { mutableStateOf(false) }
    TextButton(onClick={showPreview=!showPreview}) {Text(if(showPreview) "Hide original" else "View original")}
    if(showPreview) DocumentPreview(actions,ref)
    x.warnings.forEach {Text(it)}
    CandidateChoices("Merchant alternatives",x.merchants.map { it.value },merchant,{merchant=it})
    CandidateChoices("Date alternatives",x.dates.map { it.value },date,{date=it})
    CandidateChoices("Total alternatives",x.totals.map { decimal(it.value) },gross,{gross=it})
    CandidateChoices("GST alternatives",x.taxes.map { decimal(it.value) },gst,{gst=it})
    Field("Merchant",merchant,{merchant=it}); Field("Date (YYYY-MM-DD)",date,{date=it}); Field("Total (AUD)",gross,{gross=it}); Field("GST (AUD)",gst,{gst=it})
    x.items.forEach {Text("${it.description} · ${money(it.grossCents)}")}
    val g=cents(gross); val t=cents(gst)
    val issues=invoiceIssues(merchant,date,gross,gst)
    ValidationMessages(issues)
    Button(enabled=!busy && issues.isEmpty(),onClick={onSave(Invoice(id(),ref,merchant.trim(),date,g!!,t))}) {Text("Confirm invoice")}
    TextButton(enabled=!busy,onClick=onCancel){Text("Cancel review")}
}
@Composable private fun ExpenseEditor(actions:ClaimActions,invoice:Invoice,allBatches:List<Batch>,batches:List<Batch>,accounts:List<String>,busy:Boolean,vehiclePercent:String?,onCancel:()->Unit,onSave:(String,Expense)->Unit) {
    var batch by rememberSaveable(invoice.id) {mutableStateOf(batches.firstOrNull()?.id)}
    var kind by rememberSaveable(invoice.id) {mutableStateOf(if(batches.firstOrNull()?.kind==BatchKind.REIMBURSEMENT) ClaimKind.REIMBURSEMENT else ClaimKind.EMPLOYMENT)}
    var description by rememberSaveable(invoice.id) {mutableStateOf(invoice.merchant)}
    val remaining = (invoice.grossCents - allBatches.flatMap { it.expenses }.filter { it.invoiceId == invoice.id }.sumOf { it.grossCents }).coerceAtLeast(0)
    var gross by rememberSaveable(invoice.id) {mutableStateOf(decimal(remaining))}
    var gst by rememberSaveable(invoice.id) {mutableStateOf(if (remaining == invoice.grossCents) invoice.gstCents?.let(::decimal).orEmpty() else "")}
    var account by rememberSaveable(invoice.id) {mutableStateOf<String?>(null)}
    var percent by rememberSaveable(invoice.id) {mutableStateOf(vehiclePercent.orEmpty())}
    var masks by rememberSaveable(invoice.id, stateSaver = androidx.compose.runtime.saveable.listSaver<List<PageRect>, Double>(
        save = { list -> list.flatMap { listOf(it.page.toDouble(),it.left,it.top,it.right,it.bottom) } },
        restore = { values -> values.chunked(5).map { PageRect(it[0].toInt(),it[1],it[2],it[3],it[4]) } }
    )) { mutableStateOf(emptyList<PageRect>()) }
    var showPreview by remember(invoice) { mutableStateOf(false) }
    Text("Allocate expense",style=MaterialTheme.typography.headlineSmall)
    Text("Remaining invoice gross: ${money(remaining)}")
    TextButton(onClick={showPreview=!showPreview}) {Text(if(showPreview) "Hide redaction editor" else "Review original and redact")}
    if(showPreview) DocumentPreview(actions,invoice.document,masks,{masks=it})
    if(masks.isNotEmpty()) Text("${masks.size} proposed redactions will be saved with this expense.")
    if(batches.isEmpty()) Text("Create a draft batch first.")
    batches.forEach { b -> Row {RadioButton(selected=batch==b.id,onClick={batch=b.id; kind=if(b.kind==BatchKind.REIMBURSEMENT) ClaimKind.REIMBURSEMENT else ClaimKind.EMPLOYMENT}); Text("${b.kind} · ${b.expenses.size} expenses") } }
    val allowed=if(batches.firstOrNull {it.id==batch}?.kind==BatchKind.REIMBURSEMENT) listOf(ClaimKind.REIMBURSEMENT) else listOf(ClaimKind.PERSONAL,ClaimKind.EMPLOYMENT,ClaimKind.VEHICLE)
    allowed.forEach { k -> Row {RadioButton(selected=kind==k,onClick={kind=k}); Text(k.name.lowercase())} }
    Field("Description",description,{description=it}); Field("Claim gross (AUD)",gross,{gross=it}); Field("Allocated invoice GST (AUD)",gst,{gst=it})
    if(kind==ClaimKind.VEHICLE) {Text("Enter invoice GST before business adjustment."); Field("Business percentage",percent,{percent=it})}
    if(kind==ClaimKind.REIMBURSEMENT) accounts.forEach { a -> Row {RadioButton(selected=account==a,onClick={account=a}); Text(a)} }
    val g=cents(gross); val t=cents(gst); 
    val issues=expenseIssues(invoice,remaining,batches.firstOrNull { it.id==batch },kind,description,gross,gst,account,accounts,percent)
    ValidationMessages(issues)
    Button(enabled=!busy && issues.isEmpty(),onClick={onSave(batch!!,Expense(id(),invoice.id,kind,invoice.date,description.trim(),g!!,t,account.takeIf {kind==ClaimKind.REIMBURSEMENT},percent.takeIf {kind==ClaimKind.VEHICLE},masks=masks))}) {Text("Save expense")}
    TextButton(enabled=!busy,onClick=onCancel){Text("Cancel")}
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

@Composable private fun ValidationMessages(issues:List<String>) {
    issues.forEach { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall) }
}
