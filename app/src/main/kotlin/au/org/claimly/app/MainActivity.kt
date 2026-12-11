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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream

/** Process-owned services survive Activity recreation; no Activity references retained. */
class ClaimlyApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    data class Runtime(val services: RuntimeServices, val documents: DocumentRuntime)
    private val activeRuntime = MutableStateFlow<Runtime?>(null)
    val currentRuntime = activeRuntime.asStateFlow()
    val runtime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        scope.async {
            val services = RuntimeServices.open(this@ClaimlyApplication)
            try {
                Runtime(services, DocumentRuntime(this@ClaimlyApplication, services)).also { activeRuntime.value = it }
            }
            catch (failure: Throwable) { services.close(); throw failure }
        }
    }

    internal suspend fun restore(expected: RuntimeServices, password: CharArray, input: () -> InputStream) {
        val previous = checkNotNull(activeRuntime.value)
        check(previous.services === expected)
        var replacementDocuments: DocumentRuntime? = null
        try {
            expected.restore(
                password, input,
                checkSettings = { settings ->
                    if (settings.appLockEnabled && !DeviceAuthentication.available(this)) {
                        throw RestoreDeviceAuthenticationRequired()
                    }
                },
                prepareRuntime = { replacementDocuments = DocumentRuntime(this, it) },
                activate = { services ->
                    activeRuntime.value = Runtime(services, checkNotNull(replacementDocuments))
                    replacementDocuments = null
                    runCatching { previous.documents.close() }
                    runCatching { ReminderWorker.configure(this, services.configuration.settings().remindersEnabled) }
                }
            )
        } finally {
            replacementDocuments?.close()
        }
    }

}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val app = application as ClaimlyApplication
        val pending = app.runtime
        setContent {
            val runtime by app.currentRuntime.collectAsState()
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(pending) {
                try { pending.await() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
            }
            val ready = runtime
            if (ready != null) key(ready.services) {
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
                var updatesOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                val updater = remember { RemoteUpdateSource(applicationContext) }
                var startupRelease by remember { mutableStateOf<RemoteUpdateSource.Release?>(null) }
                var startupChecked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var revision by remember { mutableIntStateOf(0) }
                LaunchedEffect(services, revision) {
                    val config = services.access { services.configuration.settings() }
                    lockRequired = config.appLockEnabled
                    percent = config.vehiclePercent
                    setup = !config.setupCompleted
                }
                if (lockRequired == null) CircularProgressIndicator()
                else if (lockRequired == true && !unlocked) AppLockScreen(this@MainActivity) { unlocked = true }
                else when (setup) {
                    true -> SetupScreen(services, { password, input -> app.restore(services, password, input) }) {
                        setup = null
                        revision++
                    }
                    false -> {
                        ClaimlyRoot(
                        services.ledger, services.storage, ready.documents.engine, services.configuration,
                        platform, percent, services, onUpdates = { updatesOpen = true }
                        ) { setup = true }
                        LaunchedEffect(updatesOpen) {
                            if (!updatesOpen && !startupChecked && updater.feed.isNotBlank()) {
                                try {
                                    startupRelease = updater.check(updater.feed)
                                    if (startupRelease != null) updatesOpen = true
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    // Startup is offline-capable. Settings can show the check error on demand.
                                }
                                startupChecked = true
                            }
                        }
                        if (updatesOpen) LocalUpdateDialog(this@MainActivity, updater, startupRelease) {
                            updatesOpen = false
                            startupRelease = null
                        }
                    }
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

internal class RestoreDeviceAuthenticationRequired : IllegalStateException()
