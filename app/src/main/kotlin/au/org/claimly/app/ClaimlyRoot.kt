package au.org.claimly.app
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import au.org.claimly.contracts.*
import au.org.claimly.core.*
import au.org.claimly.data.Ledger
import au.org.claimly.ui.*
/** Host supplies durable ledger, encrypted storage, real document engine and approved templates. */
@Composable fun ClaimlyRoot(ledger: Ledger, storage: DocumentAccess, documents: DocumentEngine, configuration: ExportConfiguration, platform: ClaimlyPlatform? = null, vehiclePercent: String? = null, services: RuntimeServices? = null, onUpdates: (() -> Unit)? = null, onSettings: (() -> Unit)? = null) {
 val actions = remember(ledger, storage, documents, configuration, services) { IoClaimActions(ClaimService(ledger, storage, documents, configuration), services) }
 ClaimlyApp(actions, platform, vehiclePercent, onSettings, onUpdates)
}
