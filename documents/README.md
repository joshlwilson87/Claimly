# Documents revision 1 / baseline 1.0
Native engine, injectable OCR, receipt candidates, JPEG/PNG/PDF preview, raster-only supporting PDF with opaque masks and final core GST. All I/O runs on IO dispatcher. Inject app-private cache directory and DocumentAccess; close MlKitRecognizer at application lifecycle end. DocumentAccess must synchronously consume streams and store atomically. No original writes. Temporary copies deleted in finally; process-death cleanup remains integration work.

Limits: 100 MiB source, 200 pages/source, 3000 pixel longest side. These are provisional safety defaults. PDF rendering uses platform renderer; embedded text extraction, multi-frame PNG rejection, high-resolution tiled OCR, multi-column/multipage item parsing, export-wide memory cap, concurrent operation limits, and instrumented verification remain pending. PDF export uses Android PdfDocument which may retain native page resources; stress test before production. Redaction geometry uses outward rounding; verify exported pixels and absence of original text on Android. EXIF flip/rotation requires eight-orientation fixture verification. Merchant heuristics are low confidence. No item GST inference. No Android SDK/Gradle build performed.

Run JVM test from baseline root: `kotlinc contracts/ClaimlyContracts.kt documents/src/main/kotlin/au/org/claimly/documents/ReceiptParser.kt documents/tests/ParserTest.kt -include-runtime -d /tmp/parser.jar && java -jar /tmp/parser.jar`.

## Revision 2
Page-aware item parsing resumes after a prior page subtotal; split total/GST labels preserve both evidence regions. This remains heuristic and may include repeated page headers or intermediate totals; all candidates require review. Mask rounding is now a pure Kotlin helper with JVM tests. Supporting exports are provisionally limited to 100 pages (not a guaranteed memory bound); cache creation is checked. An optional embedded-text backend interface is supplied but not wired or implemented; OCR remains authoritative. Android SDK tests remain outstanding.

R2 JVM command: `kotlinc contracts/ClaimlyContracts.kt documents/src/main/kotlin/au/org/claimly/documents/{ReceiptParser,MaskGeometry}.kt documents/tests/*.kt -include-runtime -d /tmp/parser.jar && java -jar /tmp/parser.jar` (Bash).

## Revision 3
Recognises first-item split descriptions and quantity/weight continuation lines, skips unpriced column headings, flags positive adjustments for sign review. Printed extended amounts are retained, not recomputed; quantity and unit price are descriptive evidence only. No inferred GST. Split descriptions remain heuristic and may attach an unrelated preceding line. Eight additional JVM checks cover quantity, split first item, discount sign, payment exclusion and explicit/ambiguous GST. Use R2 test command unchanged.

## Revision 4
Replaces Android PdfDocument with a streaming PDF 1.4 writer. Each page is composed on a 1190×1684 bitmap, then losslessly compressed row by row into a single RGB image. Only object offsets and page IDs are retained across pages. Headers are rasterized too. The 100-page limit remains; output disk usage and concurrent operations are not yet bounded. This intentionally reduces export resolution to approximately 144 dpi; review small invoice text on device. JVM structural tests and independent MuPDF decoding of synthetic two-page output passed, including exact RGB pixels and absence of searchable text. Android composition and actual masked exports remain untested. Run JVM command with RasterPdfWriter added to the brace expansion in R2. The test writes /tmp/claimly-r04-test.pdf for independent decoding.

## Revision 5
Serializes extract, preview and export across engine instances within one process using a coroutine Mutex. Bounds export temporary files to 256 MiB and accumulated OCR lines to 100,000; source limit remains 100 MiB. Checks cancellation after OCR and before storage. Failed raster page writes poison the writer so incomplete output cannot be finalized. Limits are provisional; orphaned files after process death, cross-process coordination, available disk checks, and atomic/cancellable storage depend on further work. Embedded PDF backend remains unimplemented. Android-specific changes not build-tested. JVM command from R4 additionally includes DocumentLimits in brace expansion.

## Revision 6
New temporary files are isolated in a dedicated scratch subdirectory. On scratch allocation, recognized regular scratch files at least 24 hours old are removed; unrelated files and symlinks are skipped. Assumes private canonical cache path and single application process; not a cross-process lease or hard aggregate quota. Legacy R05 scratch files are deliberately untouched. Cleanup is best effort, not secure erasure. JVM command from R5 additionally includes TemporaryDocuments. Android integration remains unverified.

## Revision 7
Conservative spatial reading order for single-column receipts, preserving input order if geometry is missing or ambiguous. Optional embedded backend now wired into the engine only when visual OCR yields no nonblank text; fallback requires page-matched evidence and adds a review warning. No concrete embedded backend supplied. Six JVM checks passed alongside prior suites. Add ReadingOrder and EmbeddedTextPolicy to the R6 compiler inputs. Android build, high-resolution OCR, malformed-document fixtures and multi-column ordering remain outstanding.

## Revision 8
OCR-specific render sizing increases PDF sampling to up to 288 dpi (4 pixels per PDF point), capped at 4200 pixels per edge and 12 million pixels per bitmap. Preview/export retain their previous edge and scale limits. Image subsampling uses ceiling division and Long arithmetic for dimension safety. These are per-bitmap limits, not a total memory guarantee; EXIF transformations and ML Kit can allocate additional buffers. Nine JVM sizing checks passed along with all prior suites. Add RenderSizing to the R7 compiler inputs. Android build and real OCR accuracy remain unverified; tiled OCR and embedded backend remain pending.

## Revision 9
Adds synthetic JPEG EXIF orientations 1–8, PNG, two-page PDF and malformed PDF/PNG fixtures with expected corner mappings and redaction verification procedure. Cancellation is checked before page rendering and image decoding. Fixtures are host-validated, not Android instrumentation results. No dependency or contract changes.

## Revision 10
Adds five Android instrumentation test methods covering eight EXIF orientations, full-page opaque preview, rendered two-page masked export, malformed input and invalid mask page rejection. Lead must configure androidTest assets source directory `tests/fixtures` relative to documents module, AndroidJUnitRunner and AndroidX test runner/JUnit dependencies if absent. Tests use injected fake OCR and in-memory output; no ML Kit accuracy or real storage atomicity coverage. Export test samples a black interior pixel per page; not a comprehensive forensic verification. Android SDK unavailable here; tests not compiled or executed. No production dependencies changed.

## Revision 11
Long, narrow oriented bitmaps (height > 3× width and >1600 pixels) use overlapping vertical OCR crops with midpoint ownership bands and page-normalized evidence remapping. Falls back to full-page OCR for missing geometry or empty tiled results. This improves recognizer input segmentation but does not recover resolution lost during initial decode. Crops are released sequentially; peak memory still includes the original bitmap. Boundary text can be missed or duplicated when OCR geometry differs between crops. Seven JVM checks passed; add ReceiptTiles to compiler inputs. Android integration and accuracy remain unverified. No new dependencies.

## Revision 12
Adds deterministic randomized mask coverage checks (10,000 rectangles), and an Android partial-preview test checking every masked and unmasked pixel, overlapping masks and repeat unmasked preview. Disables bitmap filtering when composing redacted pages to avoid blending adjacent visible pixels into masked edges; this may reduce visual quality and does not guarantee output-space coverage of subpixel masks. Android tests not compiled or run. All JVM suites passed using the R11 compiler inputs. No dependency changes.

## Revision 13
Adds a second opaque mask in final sheet pixel coordinates after bitmap composition, with outward rounding and validated destination bounds. Existing source masks remain in place. 10,001 output geometry checks and all previous JVM suites passed. Android rendering and forensic export tests remain unexecuted. No new dependencies.

## Revision 14
Original-resolution region decoding for upright long JPEG/PNG receipts (height 4201–100000, width at most 4200, aspect ratio >3, at most 64 overlapping tiles). Uses existing midpoint ownership and normalized evidence remapping; falls back to existing OCR for unsupported orientation, unavailable decoder, empty results or missing geometry. Decoder and crops released in finally. No new dependencies. Region decode exceptions may still propagate; transparent PNG regions are not explicitly white-composited in this path. Android code not compiled or run; native decoder memory and OCR accuracy require device testing. Eight planning assertions and all previous JVM suites passed. Add RegionOcrPlan to compiler inputs.

## Revision 15
Regional OCR now composites alpha-bearing crops against white, matching whole-image OCR. Unsupported region decoder arguments trigger the existing whole-image fallback; cancellation, recognizer failures and memory errors are not swallowed. Both crop and composited bitmap are released in finally. Alpha compositing can temporarily double crop bitmap memory. Android build and transparent PNG device verification remain outstanding. Embedded PDF backend still requires a lead-approved dependency or supported platform API.

## Revision 16
Adds an Android cancellation instrumentation test with an injected suspending recognizer, verifying bitmap recycling, scratch cleanup, absence of stored exports and subsequent acquisition of the process-wide operation lock. Uses an isolated cache directory and bounded waits for entry and subsequent preview. This does not simulate ML Kit's non-cancellable native task or cancellation during DocumentAccess.store. Android SDK unavailable; test not compiled or executed.

## Revision 17
See PREBUILD_AUDIT.md for current build gates and known risks. R17 adds defensive stream, tiled geometry and export entry checks. All existing JVM suites passed; Android changes remain uncompiled.
