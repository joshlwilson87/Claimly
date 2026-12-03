package au.org.claimly.app

/** No network or installation side effects. A candidate must be a newer build of the same signed app. */
internal object UpdatePolicy {
    data class Identity(val packageName: String, val version: Long, val signers: Set<String>)
    private val fingerprint = Regex("[0-9a-f]{64}")

    fun rejection(installed: Identity, candidate: Identity): String? = when {
        installed.packageName.isBlank() || candidate.packageName != installed.packageName ->
            "This APK belongs to a different application."
        installed.version < 1 || candidate.version <= installed.version ->
            "This APK is not newer than the installed version."
        installed.signers.isEmpty() || installed.signers.any { !fingerprint.matches(it) } ||
            candidate.signers != installed.signers ->
            "The APK signing certificate does not match Claimly."
        else -> null
    }
}
