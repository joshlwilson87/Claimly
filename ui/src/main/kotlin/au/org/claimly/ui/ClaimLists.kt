package au.org.claimly.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.*

@Composable
internal fun ReceiptList(
    invoices: List<Invoice>,
    allocations: Map<String, ReceiptAllocation>,
    query: String,
    status: ReceiptStatus,
    busy: Boolean,
    onQuery: (String) -> Unit,
    onStatus: (ReceiptStatus) -> Unit,
    onImport: () -> Unit,
    onScan: (() -> Unit)?,
    onAllocate: (Invoice) -> Unit
) {
    val matching = remember(invoices, allocations, query) {
        filterReceipts(invoices, allocations, query, ReceiptStatus.ALL)
    }
    val counts = remember(matching, allocations) { matching.groupingBy { allocations.getValue(it.id).status }.eachCount() }
    val visible = if (status == ReceiptStatus.ALL) matching else matching.filter { allocations.getValue(it.id).status == status }
    Text("Receipts", style = MaterialTheme.typography.headlineSmall)
    if (onScan == null) PrimaryAction("Import receipt", !busy, onImport)
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionTile("Scan receipt", !busy, onScan, Modifier.weight(1f))
        ActionTile("Import receipt", !busy, onImport, Modifier.weight(1f))
    }
    Panel {
        Field("Search merchant, date or amount", query, onQuery)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReceiptStatus.entries.forEach { option ->
                val count = if (option == ReceiptStatus.ALL) matching.size else counts.getOrDefault(option, 0)
                FilterChip(selected = status == option, onClick = { onStatus(option) }, label = { Text("${option.label()} ($count)") })
            }
        }
        Text("${visible.size} of ${invoices.size} receipts", style = MaterialTheme.typography.bodySmall)
    }
    if (visible.isEmpty()) Panel { Text(if (invoices.isEmpty()) "No receipts yet." else "No matching receipts.") }
    visible.forEach { invoice ->
        val allocation = allocations.getValue(invoice.id)
        Panel(accented = allocation.status == ReceiptStatus.UNALLOCATED) {
            Text(invoice.merchant, style = MaterialTheme.typography.titleMedium)
            StatusLabel(allocation.status.label())
            Text("${invoice.date} · ${money(invoice.grossCents)}")
            if (allocation.status == ReceiptStatus.PARTIAL) Text("${money(allocation.remaining)} remaining")
            OutlinedButton(onClick = { onAllocate(invoice) }, enabled = !busy) {
                Text(if (allocation.remaining > 0) "Allocate to claim" else "View receipt")
            }
        }
    }
}

private fun ReceiptStatus.label() = when (this) {
    ReceiptStatus.ALL -> "All"
    ReceiptStatus.UNALLOCATED -> "Unallocated"
    ReceiptStatus.PARTIAL -> "Partially allocated"
    ReceiptStatus.ALLOCATED -> "Allocated"
}

internal fun BatchState.label() = name.lowercase().replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClaimsList(
    batches: List<Batch>,
    names: Map<String, String>,
    busy: Boolean,
    onCreate: () -> Unit,
    onActions: (Batch) -> Unit = {},
    onOpen: (Batch) -> Unit
) {
    Text("Claims", style = MaterialTheme.typography.headlineSmall)
    PrimaryAction("Create new draft", !busy, onCreate)
    if (batches.isEmpty()) Panel { Text("No claims yet.") }
    BatchState.entries.forEach { state ->
        val group = batches.asReversed().filter { it.state == state }
        if (group.isNotEmpty()) {
            val heading = if (state == BatchState.DRAFT) "Drafts" else state.label()
            Text("$heading (${group.size})", style = MaterialTheme.typography.titleMedium)
            group.forEach { batch ->
                OutlinedCard(modifier = Modifier.fillMaxWidth().combinedClickable(enabled = !busy, onClick = { onOpen(batch) }, onLongClick = { onActions(batch) }, onLongClickLabel = "Claim actions")) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(names.getValue(batch.id), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton(enabled = !busy, onClick = { onActions(batch) }) { Text("⋯") }
                        }
                        Text(batch.amountSummary(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
