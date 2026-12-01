# Integration R1
Core R11 + UI R9, canonical contracts v1 unchanged. UI tree copied verbatim. App-owned composition root and IO dispatcher wrapper added. Wrapper compiled with local Kotlin coroutines JAR; all six UI JVM smoke suites rerun (39 checks). Compose root not compiled. No Android SDK build attempted. No document engine implementation included yet.

## Remaining integration gates
- Real DocumentEngine, approved blank template configuration, Room/Keystore initialization, Activity and Gradle build.
- Implement ClaimlyPlatform with narrow FileProvider paths, capture cleanup and export-only sharing. Do not expose originals.
- Add durable item review, extraction recovery, page count, historical export retrieval, reports/reminders/backup UI via approved contract revision. Existing UI settings explicitly marks these unavailable.
- Review dark primary contrast adjustment, lifecycle cancellation, export cleanup and restore activation.
- Compile and test Android debug/release; verify no mock implementation in release.
