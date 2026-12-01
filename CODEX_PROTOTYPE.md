# Claimly first Android prototype

Import this archive at repository root into a dedicated branch of the private Claimly repository. Preserve all three development streams. Do not commit private invoices, credentials or populated spreadsheets. No automatic release or update distribution.

1. Use JDK 17, Gradle 8.9 and Android SDK 35. Run `gradle --no-daemon :app:assembleDebug`. Resolve actual compiler/resource/dependency errors with minimal changes; do not substitute mock services for production. Run again until successful.
2. Run the Android verification workflow. The debug APK is uploaded before lint and instrumentation compilation so it remains retrievable if subsequent verification fails. Report those failures separately. Run `bash scripts/check-core.sh` using Kotlin 2.0-compatible compiler; this covers configuration and reviewed-invoice registration only, not the full suite.
3. Provide a direct GitHub Actions run link and the debug APK artifact. Debug application ID is au.org.claimly.prototype, isolated from future production installation. Debug signing may vary between CI runs; do not promise seamless updates.
4. Test with synthetic receipts only: cold launch, setup skip, blank template import, receipt photo/PDF import, review and save, manual expense, batch export, share, restart and persistence. Check duplicate and overclaim rejection, and inspect exported workbook and supporting PDF. Report which steps were actually exercised. Do not use real financial records until recovery and privacy testing are complete.

Known gaps: reviewed-item UI is not wired to atomic ledger registration; backup restoration is not connected to live Room; OneDrive is unfinished; biometric startup lock does not relock on inactivity; redaction requires device verification. Keep these limitations visible in prototype handover. Do not imply successful Android compilation until the build actually passes.
