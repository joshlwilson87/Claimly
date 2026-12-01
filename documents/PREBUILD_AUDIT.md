# R17 pre-build audit
Reviewed R16 production Kotlin, instrumentation source, README and baseline contracts. R17 changes only document-owned files. Host JVM regression suite passed; Android SDK unavailable.

## Build gate
- Wire documents sources and fixture assets (`tests/fixtures`) into Android module. Include AndroidX ExifInterface, bundled ML Kit Latin text recognition, coroutines Android and play-services await adapter. Use API 26+ or Java time desugaring. Do not add PDFBox for first build: embedded backend is optional and defaults to null.
- Inject app-private cache and DocumentAccess; storage must consume stream before returning, commit atomically and coordinate cancellation with core. Keep recognizer alive for engine lifetime; close only when operations are finished.
- Compile main and androidTest sources; run instrumentation on device/emulator. Verify EXIF 1–8, malformed inputs, cancellation, partial masks and multipage output. Run actual bundled OCR offline on fixture and real consented receipts.
- Verify UI mask coordinates correspond to displayed image bounds, not letterboxed view bounds. Core must pass final claim GST and ordered entries; duplicate references rejected. Contract lacks page count; coordinate navigation with lead rather than changing contract.

## Findings and fixes
- Zero-progress input streams could spin: now fail explicitly.
- Tiled OCR could silently drop wrong-page geometry: now falls back to whole-page recognition.
- Export entry count now checked before creating scratch output (100 maximum; existing writer still enforces 100 pages).
- Parser clears stale pending labels when skipping post-total nonmetadata lines. Conservative behavior; split GST/total labels remain supported.

## Remaining risks
- HIGH: Android rendering/redaction and EXIF behavior unverified. Before production inspect exported PDF objects and pixel coverage, including partial masks and scaling; original source must remain unchanged. Raster-only writer does not copy original objects, but this is not certification of Android workflow.
- HIGH: DocumentAccess atomicity/cancellation cannot be guaranteed by document engine; cancellation after commit can orphan a stored export. Core owns recovery.
- MEDIUM: bitmap caps are per allocation; transforms and ML Kit may increase peak memory. Stress test on low-memory devices. ML Kit cancellation intentionally waits for native task completion; do not recycle bitmap early.
- MEDIUM: parser is heuristic; ambiguous dates/totals, repeated headers, multiline and multicolumn layouts require review. No inferred item GST. No embedded backend yet.
- MEDIUM: 144 dpi supporting PDF can lose small text; test readability. Source 100 MiB, 200 pages, export 100 pages/256 MiB, OCR 100k lines; limits provisional. Scratch cleanup best effort, single process, 24h; not secure erasure.
- MEDIUM: native decoder malformed-input behavior and animated PNG handling not verified. Only JPEG/PNG/PDF supported. No password UI for encrypted PDFs.
- LOW: README historical sections describe superseded behavior; use this audit and latest revision notes for integration.

## Host regression command
```bash
kotlinc contracts/ClaimlyContracts.kt documents/src/main/kotlin/au/org/claimly/documents/{ReceiptParser,MaskGeometry,RasterPdfWriter,DocumentLimits,TemporaryDocuments,ReadingOrder,EmbeddedTextPolicy,RenderSizing,ReceiptTiles,RegionOcrPlan}.kt documents/tests/*.kt -include-runtime -d /tmp/claimly-r17.jar
java -jar /tmp/claimly-r17.jar
```
All 12 existing suites passed, including 20,001 geometry cases. New Android changes not compiled. No GitHub changes.
