# Baseline 1.0 status
Python reference: finance, export planning, receipt fields/items, XLSX writer, SQLite persistence, document processing. 70 tests rerun successfully. Native Android modules not implemented or built. Remaining: native ports, database edits/snapshots/item allocation, reports/reminders, backup, UI, local OCR, redaction preview, Android integration and CI. Reference limitations: conservative regex parsing, no OCR geometry, rasterizes all PDF pages, basic template validation, no encryption, no full Excel visual audit.

Revision 5: reminder persistence tested; Android notification worker written.

Revision 9: bounded backup collection primitive implemented and tested (6 checks); not yet wired to live runtime.

Revision 10: settings integration and editable vehicle default; see INTEGRATION_R10.md.
