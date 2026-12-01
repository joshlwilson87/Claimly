# Interface revision 1
Entry point: ClaimlyApp(actions: ClaimActions). Add source to Android Compose module under lead-controlled build. Requires Compose Material3, foundation, activity-compose, coroutines, Android java.time support (API 26 or desugaring). No versions pinned. Temporary wordmark and palette only. No direct DB/OCR access; SAF document picker passes stream to injected action. Core must enforce all validation, allocation limits and lifecycle invariants. Dashboard totals are gross only, not final reimbursable amounts. No fake production success for unsupported features.
Next: camera capture, extraction retry and candidate selection, item allocation, redaction preview, confirmation dialogs, mock actions and previews, responsive layouts, saved state, accessibility and instrumented tests. Current in-memory navigation/form state is not process-death safe. Import stream opening should move off main thread in next revision. Android build not run; no Gradle/SDK toolchain verified. No private data included.

## Revision 2 branding
Use src/main/res alongside Kotlin sources; preserve claimly_wordmark_light/dark resource names. branding/ contains the supplied original kit for integration reference, not runtime packaging. Lead owns launcher manifest, density-specific mipmap resources, Android 12 splash configuration and Gradle namespace. Dashboard uses real draft gross and counts, not mock financial-year or GST totals. Add receipt currently opens SAF, not camera. Settings remains a navigation destination until reports contract exists. System appearance only. Dark primary is exact supplied token; contrast must be verified before release. Resource lookup fallback avoids assuming lead namespace; resource shrinking may require keep rules. No new library dependency.

R3 adds original preview, normalized drag masks with undo/clear, and in-session retry of failed extraction. Preview errors are recoverable by previous-page navigation or retry. Mask overlays are proposals only; validate actual exported redaction with document engine. Run MaskSmoke.kt with canonical contracts and MaskGeometry.kt using kotlinc. Compose build remains unverified.

## R4
Receipt search and allocation filters, newest-first sorting, alternative extraction candidate chips, saved tab and filter state. See HANDOFF.md for validation and limitations.

## R5
Debug source set contains MockClaimActions; instantiate and call seed() once in a debug-only composition root. Never use in production. Synthetic extraction and raw single-page image preview only; export deliberately fails. Compile MockSmoke with canonical contracts and mock source using kotlinc. Allocation editor defaults to remaining gross, leaves GST unknown on partial allocation and resets category when switching batch types. Android compilation remains unverified.

## R6
Batch summaries distinguish known GST from unknown and pre-adjustment gross from final claim amounts. Back and cancel request discard confirmation. Scalar fields use rememberSaveable but editing objects and masks are still in memory. Import stream work runs on Dispatchers.IO. Run BatchTotalsSmoke with canonical contracts and BatchTotals.kt. Camera and Android compilation remain pending.

## R9 freeze candidate
Use root HANDOFF.md for current integration status; earlier revision notes above are historical. All standalone smoke suites passed. Android build remains unverified. Dark primary adjusted for contrast; review with branding owner. No new dependencies or contract changes.
