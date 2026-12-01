# Requests to lead — baseline 1.0
- Persist confirmed item IDs, amounts and regions and expose them per invoice; Extraction alone is not durable. Provide item review/update API.
- Provide page count and preview format contract, and draft expense retrieval/update semantics for masks and allocations.
- Provide reports (financial year, claim GST and business/personal split), recurring reminders, backup/restore status and actions.
- Provide export snapshot retrieval and safe share/save destination API using opaque DocumentRef, not private paths.
- Confirm camera capture URI ownership and cleanup, import recovery and cancellation semantics; allow extraction retry on stored original.
- Confirm expense edit/upsert semantics and supported batch/kind combinations.
- R3: preview assumes encoded rotation-corrected bitmap; confirm MIME and page count. Proposed `suspend fun pageCount(document: DocumentRef): Int`. Confirm document engine permanently removes masked content from exported PDF; UI overlay is not security enforcement.

R6 camera integration: request lead approval for an app-owned FileProvider with a narrowly scoped cache subdirectory, or an injected capture URI provider. UI will use TakePicture and import the full-resolution JPEG via ClaimActions, then clean up temporary capture. No manifest changes made in UI stream.

R8: optional UI-owned ClaimlyPlatform bridge added; lead may implement and inject it via ClaimlyApp(actions, platform). No shared contract change. Host must provide main-safe methods, private writable content URI, idempotent cleanup and safe export URI grants. Without bridge, picker remains available and sharing is explicitly unavailable. Host should sweep abandoned capture files after process death.
