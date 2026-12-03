package au.org.claimly.app

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

/** Android package inspection; the system installer performs final cryptographic verification. */
internal class ApkInspector(private val context: Context) {
    @Suppress("DEPRECATION")
    private val flags = if (Build.VERSION.SDK_INT >= 28)
        PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun identity(info: PackageInfo): UpdatePolicy.Identity {
        val signatures = if (Build.VERSION.SDK_INT >= 28)
            info.signingInfo?.apkContentsSigners else info.signatures
        val signers = signatures.orEmpty().map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }.toSet()
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return UpdatePolicy.Identity(info.packageName, version, signers)
    }

    @Suppress("DEPRECATION")
    fun installed(): UpdatePolicy.Identity =
        identity(context.packageManager.getPackageInfo(context.packageName, flags))

    @Suppress("DEPRECATION")
    fun candidate(file: File): UpdatePolicy.Identity {
        require(file.isFile && file.length() in 1..MAX_APK_BYTES) { "Invalid APK file size." }
        val info = requireNotNull(context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)) {
            "The selected file is not a readable APK."
        }
        return identity(info)
    }

    fun validate(file: File): UpdatePolicy.Identity {
        val candidate = candidate(file)
        UpdatePolicy.rejection(installed(), candidate)?.let { throw IllegalArgumentException(it) }
        return candidate
    }

    companion object { const val MAX_APK_BYTES = 150L * 1024 * 1024 }
}
