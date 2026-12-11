package au.org.claimly.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.Batch
import au.org.claimly.contracts.BatchKind

@Composable
internal fun Panel(
    title: String? = null,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    tonal: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (tonal) colors.secondaryContainer else colors.surface,
        contentColor = if (tonal) colors.onSecondaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (accented) colors.primary else colors.outline)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            content()
        }
    }
}

@Composable
internal fun ChoiceTile(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    Panel(
        modifier = modifier.heightIn(min = 52.dp).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        accented = selected,
        tonal = selected
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
internal fun ActionTile(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.heightIn(min = 60.dp)
    ) { Text(label) }
}

@Composable
internal fun PrimaryAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(label) }
}

@Composable
internal fun StatusLabel(label: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

internal fun BatchKind.label() = when (this) {
    BatchKind.REIMBURSEMENT -> "Reimbursement"
    BatchKind.MDBA -> "MDBA"
}

// The ledger persists insertion order; naming by that order also works for older drafts.
internal fun batchNames(batches: List<Batch>): Map<String, String> {
    val counts = mutableMapOf<BatchKind, Int>()
    return batches.associate { batch ->
        val number = counts.getOrDefault(batch.kind, 0) + 1
        counts[batch.kind] = number
        batch.id to (batch.name ?: "${batch.kind.label()} claim $number")
    }
}

internal fun Batch.amountSummary() = "${expenses.size} expenses · ${money(summarizeBatch(this).gross)}"
