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

    var receiptItems by remember(invoice.id) { mutableStateOf(emptyList<AllocatableReceiptItem>()) }
    LaunchedEffect(actions, invoice.id) {
        try { receiptItems = actions.receiptItems(invoice.id) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { receiptItems = emptyList() }
    }
    var selectedItems by rememberSaveable(invoice.id) { mutableStateOf(arrayListOf<String>()) }
    var confirmZeroGst by rememberSaveable(invoice.id) { mutableStateOf(false) }
    val picked = receiptItems.filter { it.item.id in selectedItems && it.remainingGross > 0 }
    val pickedGross = picked.fold(java.math.BigInteger.ZERO) { value, item -> value + item.remainingGross.toBigInteger() }
    val pickedGst = picked.fold(java.math.BigInteger.ZERO) { value, item -> value + (item.remainingGst ?: 0).toBigInteger() }
    val allocationGross = if (picked.isEmpty()) gross else pickedGross.toBigDecimal().movePointLeft(2).toPlainString()
    val allocationGst = if (picked.isEmpty()) gst else if (picked.any { it.remainingGst == null } && !confirmZeroGst) "" else
        pickedGst.toBigDecimal().movePointLeft(2).toPlainString()
    val allocationDescription = picked.joinToString(", ") { it.item.description.ifBlank { invoice.merchant } }
        .take(240).ifBlank { description }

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
    val availableItems = receiptItems.filter { it.remainingGross > 0 }
    if (availableItems.isNotEmpty()) Panel("Select receipt items") {
        var page by rememberSaveable(invoice.id) { mutableIntStateOf(0) }
        val last = availableItems.lastIndex / 12
        val current = page.coerceIn(0, last)
        availableItems.drop(current * 12).take(12).forEach { row ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(row.item.id in selectedItems, { checked ->
                    selectedItems = ArrayList(if (checked) selectedItems + row.item.id else selectedItems - row.item.id)
                    confirmZeroGst = false
                }, enabled = !busy)
                Text("${row.item.description.ifBlank { "Receipt item" }} · ${money(row.remainingGross)}")
            }
        }
        if (last > 0) Row {
            TextButton(enabled = current > 0, onClick = { page = current - 1 }) { Text("Previous items") }
            TextButton(enabled = current < last, onClick = { page = current + 1 }) { Text("Next items") }
        }
        if (picked.isNotEmpty()) {
            if (picked.any { it.remainingGst == null }) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(confirmZeroGst, { confirmZeroGst = it }, enabled = !busy)
                Text("I verified zero GST for the selected items with missing GST")
            }
            TextButton(onClick = { selectedItems = arrayListOf(); confirmZeroGst = false }) { Text("Use a manual amount") }
            if (pickedGross < invoice.grossCents.toBigInteger()) Text("Review the original and redact unrelated private details before export.")
        }
        val itemNames = picked.joinToString(" ") { it.item.description }
        val hints = accounts.filter { candidate ->
            Regex("\\b" + Regex.escape(candidate) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(itemNames)
        }
        hints.singleOrNull()?.let { Text("Possible reimbursement account: $it") }
    }
    Panel("Allocation details") {
        Field("Description", allocationDescription, { description = it }, picked.isEmpty())
        Field("Claim gross (AUD)", allocationGross, { gross = it }, picked.isEmpty())
        Field("Allocated invoice GST (AUD)", allocationGst, { gst = it }, picked.isEmpty())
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
    val issues = expenseIssues(invoice, remaining, selected, kind, allocationDescription, allocationGross, allocationGst, account, accounts, percent)
    ValidationMessages(issues)
    PrimaryAction("Confirm allocation", !busy && issues.isEmpty()) {
        onSave(requireNotNull(selected).id, Expense(
            UUID.randomUUID().toString(), invoice.id, kind, invoice.date, allocationDescription.trim(),
            requireNotNull(cents(allocationGross)), cents(allocationGst), account.takeIf { kind == ClaimKind.REIMBURSEMENT },
            percent.takeIf { kind == ClaimKind.VEHICLE },
            allocations = picked.map {
                Allocation(it.item.id, it.remainingGross, it.remainingGst ?: if (confirmZeroGst) 0L else null)
            }, masks = masks
        ))
    }
    TextButton(enabled = !busy, onClick = onCancel) { Text("Cancel") }
}
