package au.org.claimly.app

import android.app.Application
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

/** Process-owned services survive Activity recreation; no Activity references retained. */
class ClaimlyApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    data class Runtime(val services: RuntimeServices, val documents: DocumentRuntime)
    val runtime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        scope.async {
            val services = RuntimeServices.open(this@ClaimlyApplication)
            try { Runtime(services, DocumentRuntime(this@ClaimlyApplication, services)) }
            catch (failure: Throwable) { services.close(); throw failure }
        }
    }
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val pending = (application as ClaimlyApplication).runtime
        setContent {
            var runtime by remember { mutableStateOf<ClaimlyApplication.Runtime?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(pending) {
                try { runtime = pending.await() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
            }
            val ready = runtime
            if (ready != null) {
                val services = ready.services
                val platform = remember(services) {
                    AndroidPlatform(this@MainActivity, services.storage) { result ->
                        services.ledger.snapshot().exports.values.any { it == result }
                    }
                }
                var setup by remember { mutableStateOf<Boolean?>(null) }
                var percent by remember { mutableStateOf<String?>(null) }
                var lockRequired by remember { mutableStateOf<Boolean?>(null) }
                var unlocked by remember { mutableStateOf(false) }
                var revision by remember { mutableIntStateOf(0) }
                LaunchedEffect(services, revision) {
                    val config = withContext(Dispatchers.IO) { services.configuration.settings() }
                    lockRequired = config.appLockEnabled
                    percent = config.vehiclePercent
                    setup = !config.setupCompleted
                }
                if (lockRequired == null) CircularProgressIndicator()
                else if (lockRequired == true && !unlocked) AppLockScreen(this@MainActivity) { unlocked = true }
                else when (setup) {
                    true -> SetupScreen(services.configuration) { setup = null; revision++ }
                    false -> ClaimlyRoot(services.ledger, services.storage, ready.documents.engine, services.configuration, platform, percent) { setup = true }
                    null -> CircularProgressIndicator()
                }
            } else MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Text(if (failed) "Claimly could not open its private storage." else "Opening Claimly…")
                        if (failed) Text("Existing records have not been reset. Close and reopen the app before seeking recovery support.")
                        else CircularProgressIndicator()
                    }
                }
            }
        }
    }
}
