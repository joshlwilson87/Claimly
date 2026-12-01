package au.org.claimly.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import au.org.claimly.contracts.Batch

@Composable internal fun BatchSummary(batch: Batch) {
    val summary = summarizeBatch(batch)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("Claim allocation summary", style=MaterialTheme.typography.titleMedium)
            Text("Allocated invoice gross: ${money(summary.gross)}")
            Text("Known allocated invoice GST: ${money(summary.knownGst)}")
            if(summary.unknownGstCount>0) Text("GST not confirmed for ${summary.unknownGstCount} expense(s)")
            if(summary.vehicleCount>0) Text("Vehicle business adjustments are applied by the claim engine at export.")
            Text("These are invoice allocations, not final payable totals.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
