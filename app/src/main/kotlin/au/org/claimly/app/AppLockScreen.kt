package au.org.claimly.app

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import au.org.claimly.ui.ClaimlyTheme
import au.org.claimly.ui.Panel
import au.org.claimly.ui.PrimaryAction

object DeviceAuthentication {
    // Strong biometric + credential is unsupported on some pre-30 devices.
    private val authenticators get() = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    fun available(context: Context) = BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    fun promptInfo() = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Claimly")
        .setSubtitle("Authenticate to access your financial records")
        .setAllowedAuthenticators(authenticators).build()
}

@Composable fun AppLockScreen(activity: FragmentActivity, onUnlocked: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val success by rememberUpdatedState(onUnlocked)
    val prompt = remember(activity) {
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { busy = false; success() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { busy = false; error = "Authentication not completed. Try again." }
        })
    }
    ClaimlyTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.Center) {
                Panel("Claimly is locked") {
                    Text("Use your device authentication to continue.")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    PrimaryAction("Unlock", !busy) {
                        error = null
                        if (!DeviceAuthentication.available(activity)) {
                            error = "Device authentication is unavailable. Restore your device screen lock or biometric settings."
                        } else {
                            try {
                                busy = true
                                prompt.authenticate(DeviceAuthentication.promptInfo())
                            } catch (_: Exception) {
                                busy = false
                                error = "Unable to start authentication."
                            }
                        }
                    }
                }
            }
        }
    }
}
