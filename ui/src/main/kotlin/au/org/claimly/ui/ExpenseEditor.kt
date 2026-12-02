package au.org.claimly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*
import java.util.UUID

@Composable
internal fun ExpenseEditor(
    actions: ClaimActions,
    invoice: Invoice,
    remaining: Long,
    batches: List<Batch>,
    names: Map<String, String>,
    accounts: List<String>,
    busy: Boolean,
    vehiclePercent: String?,
    onCreateDraft: (BatchKind, (Batch) -> Unit) -> Unit,
    onCancel: () -> Unit,
    onSave: (String, Expense) -> Unit
) {
    val drafts = batches.asReversed().filter { it.state == BatchState.DRAFT }
    var claimType by rememberSaveable(invoice.id) { mutableStateOf(drafts.firstOrNull()?.kind ?: BatchKind.REIMBURSEMENT) }
    var reimbursementDraft by rememberSaveable(invoice.id) { mutableStateOf<String?>(null) }
    var mdbaDraft by rememberSaveable(invoice.id) { mutableStateOf<String?>(null) }
    var mdbaCategory by rememberSaveable(invoice.id) { mutableStateOf(ClaimKind.EMPLOYMENT) }
    var description by rememberSaveable(invoice.id) { mutableStateOf(invoice.merchant) }
    var gross by rememberSaveable(invoice.id) { mutableStateOf(decimal(remaining)) }
    var gst by rememberSaveable(invoice.id) {
        mutableStateOf(if (remaining == invoice.grossCents) invoice.gstCents?.let(::decimal).orEmpty() else "")
    }
    var account by rememberSaveable(invoice.id) { mutableStateOf<String?>(null) }
    var percent by rememberSaveable(invoice.id) { mutableStateOf(vehiclePercent.orEmpty()) }
    var masks by rememberSaveable(invoice.id, stateSaver = listSaver<List<PageRect>, Double>(
        save = { list -> list.flatMap { listOf(it.page.toDouble(), it.left, it.top, it.right, it.bottom) } },
        restore = { values -> values.chunked(5).map { PageRect(it[0].toInt(), it[1], it[2], it[3], it[4]) } }
    )) { mutableStateOf(emptyList<PageRect>()) }
    var showPreview by rememberSaveable(invoice.id) { mutableStateOf(false) }

    val visibleDrafts = drafts.filter { it.kind == claimType }
    val preferred = if (claimType == BatchKind.REIMBURSEMENT) reimbursementDraft else mdbaDraft
    val selected = visibleDrafts.firstOrNull { it.id == preferred } ?: visibleDrafts.firstOrNull()
    val kind = if (claimType == BatchKind.REIMBURSEMENT) ClaimKind.REIMBURSEMENT else mdbaCategory
    fun selectDraft(draft: Batch) {
        when (draft.kind) {
            BatchKind.REIMBURSEMENT -> reimbursementDraft = draft.id
            BatchKind.MDBA -> mdbaDraft = draft.id
        }
    }

    Text(if (remaining > 0) "Allocate expense" else "Receipt allocation", style = MaterialTheme.typography.headlineSmall)
    Panel(invoice.merchant, tonal = true) {
        Text("${invoice.date} · Receipt total ${money(invoice.grossCents)}")
        Text("Remaining to allocate", style = MaterialTheme.typography.labelLarge)
        Text(money(remaining), style = MaterialTheme.typography.headlineSmall)
        OutlinedButton(onClick = { showPreview = !showPreview }) {
            Text(if (showPreview) "Hide redaction editor" else "Review original and redact")
        }
        if (showPreview) DocumentPreview(actions, invoice.document, masks, { masks = it })
        if (masks.isNotEmpty()) Text("${masks.size} proposed redactions will be saved with this expense.")
    }
    if (remaining == 0L) {
        TextButton(enabled = !busy, onClick = onCancel) { Text("Back to receipts") }
        return
    }
    Panel("Claim type") {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(BatchKind.REIMBURSEMENT, BatchKind.MDBA).forEach { type ->
                ChoiceTile(type.label(), type == claimType, !busy, { claimType = type }, Modifier.weight(1f))
            }
        }
    }
    PrimaryAction("Create new draft", !busy) { onCreateDraft(claimType, ::selectDraft) }
    Panel("Existing drafts") {
        if (visibleDrafts.isEmpty()) Text("No ${claimType.label()} drafts yet.")
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            visibleDrafts.forEach { draft ->
                ChoiceTile(names.getValue(draft.id), selected?.id == draft.id, !busy, { selectDraft(draft) }, detail = draft.amountSummary())
            }
        }
    }
    Panel("Allocation details") {
        Field("Description", description, { description = it })
        Field("Claim gross (AUD)", gross, { gross = it })
        Field("Allocated invoice GST (AUD)", gst, { gst = it })
    }
    if (claimType == BatchKind.MDBA) Panel("MDBA category") {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ClaimKind.PERSONAL, ClaimKind.EMPLOYMENT, ClaimKind.VEHICLE).forEach { category ->
                ChoiceTile(category.name.lowercase().replaceFirstChar { it.uppercase() }, kind == category, !busy, { mdbaCategory = category })
            }
        }
        if (kind == ClaimKind.VEHICLE) {
            Text("Enter invoice GST before business adjustment.")
            Field("Business percentage", percent, { percent = it })
        }
    } else Panel("Reimbursement account") {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { name -> ChoiceTile(name, account == name, !busy, { account = name }) }
        }
    }
    val issues = expenseIssues(invoice, remaining, selected, kind, description, gross, gst, account, accounts, percent)
    ValidationMessages(issues)
    PrimaryAction("Confirm allocation", !busy && issues.isEmpty()) {
        onSave(requireNotNull(selected).id, Expense(
            UUID.randomUUID().toString(), invoice.id, kind, invoice.date, description.trim(),
            requireNotNull(cents(gross)), cents(gst), account.takeIf { kind == ClaimKind.REIMBURSEMENT },
            percent.takeIf { kind == ClaimKind.VEHICLE }, masks = masks
        ))
    }
    TextButton(enabled = !busy, onClick = onCancel) { Text("Cancel") }
}
