# Long receipts and Smart Reading

Open **Dashboard → Scan receipt → Long receipt**. Capture the top, then move down while retaining several readable overlapping lines. Tap the camera preview to focus and turn the torch on if needed. Tap a thumbnail to inspect, reorder, retake or remove that section. **Keep draft** leaves the encrypted sections available when you return. **Save and read receipt** creates one document. The same menu offers the standard camera and image/PDF import.

Claimly keeps the original JPEGs as ordered PDF pages. Local OCR reads each page separately. Matching text and row geometry at adjacent boundaries can connect the reading across pages. If the match is uncertain, Claimly retains both readings and asks you to check. Evidence pages always remain available for preview and redaction. Capture supports up to 48 sections and 24 MiB of JPEG input, whichever comes first.

The review screen lets you correct transaction details and item amounts, mark adjustments, and deselect uncertain rows. The allocation screen supports whole remaining reviewed items or manually entered amounts. Explicitly confirm zero GST for selected items with unknown tax only if the evidence supports it. Refund and discount lines can inform reconciliation on a positive receipt. The existing ledger requires positive receipt and expense totals.

## Smart Reader

Local OCR and receipt interpretation work offline. For independent image-based reading, select **Read with AI** after capture or import, or **Retry with AI** from an offline review. A successful retry replaces unsaved review fields and highlights notable discrepancies. Verify financial fields and line items before saving.

An OpenAI API user with billing and access to `gpt-5.4-mini` can enter an API key in **Settings → Smart Reader**. Existing Claimly API keys remain in the same encrypted device storage, outside backups. The reader starts in **Ask each time** on upgrade. Choose **Prefer AI Smart Reader** and accept the new image disclosure to start AI directly on future imports. **Prefer offline reading** can be restored at any time.

Only the selected receipt is sent. Claimly sends re-encoded JPEG photographs, original captured sections re-encoded individually, or rendered PDF pages. Re-encoding strips image metadata and keeps visible content, including any private details printed on the receipt. At most three new images are submitted at a time, with the previous image as overlap context when needed. The AI path accepts files up to 32 MiB, 48 PDF pages and 64 image sections. Very long images may need to be split or read offline. If requests fail or are cancelled, the original remains available for either reader.

Claimly disables OpenAI response storage via `store: false`. OpenAI's API data handling policies still apply. Settings records returned input and output token counts and estimated USD charges. The displayed estimate uses the standard rates of $0.75 per million input and $4.50 per million output tokens, before discounts or other charges.

## First Galaxy S22 check

1. Install the permanently signed update over the current Claimly installation and confirm an existing draft opens.
2. Use a synthetic long receipt. Capture two overlapping sections, use torch and tap-to-focus, then leave and resume the draft.
3. Retake or reorder a section. Finish the receipt, check every PDF page, and verify repeated purchases and GST in review.
4. Allocate selected items, preview and redact unrelated details, then export and open the supporting PDF. Repeat the capture in airplane mode to check the offline path.
