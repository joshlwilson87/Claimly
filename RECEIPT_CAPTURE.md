# Long receipts and Smart Reading

Open **Dashboard → Scan receipt → Long receipt**. Capture the top, then move down while retaining several readable overlapping lines. Tap the camera preview to focus and turn the torch on if needed. Tap a thumbnail to inspect, reorder, retake or remove that section. **Keep draft** leaves the encrypted sections available when you return. **Save and read receipt** creates one document. The same menu offers the standard camera and image/PDF import.

Claimly keeps the original JPEGs as ordered PDF pages. Local OCR reads each page separately. Matching text and row geometry at adjacent boundaries can connect the reading across pages. If the match is uncertain, Claimly retains both readings and asks you to check. Evidence pages always remain available for preview and redaction. Capture supports up to 48 sections and 24 MiB of JPEG input, whichever comes first.

The review screen lets you correct transaction details and item amounts, mark adjustments, and deselect uncertain rows. The allocation screen supports whole remaining reviewed items or manually entered amounts. Explicitly confirm zero GST for selected items with unknown tax only if the evidence supports it. Refund and discount lines can inform reconciliation on a positive receipt. The existing ledger requires positive receipt and expense totals.

## Optional OpenAI review

Local OCR and receipt interpretation work offline with no credentials. OCR uses the existing on-device ML Kit recognizer. Reconciliation and local category hints are deterministic. This milestone uses no separate on-device generative model, so the core flow does not depend on device-specific model availability.

An OpenAI API user with billing and access to `gpt-4.1-mini` can enter a project API key in **Settings → Optional OpenAI review**. Claimly encrypts the key with Android Keystore and leaves it out of backups. Each request needs explicit consent. It sends a limited set of sanitized text and amount candidates, and accepts suggestions that refer to those candidates. Claimly sends no images or dedicated payment fields. Suggestions require the owner's review before saving. A ChatGPT subscription and API billing are separate.

## First Galaxy S22 check

1. Install the permanently signed update over the current Claimly installation and confirm an existing draft opens.
2. Use a synthetic long receipt. Capture two overlapping sections, use torch and tap-to-focus, then leave and resume the draft.
3. Retake or reorder a section. Finish the receipt, check every PDF page, and verify repeated purchases and GST in review.
4. Allocate selected items, preview and redact unrelated details, then export and open the supporting PDF. Repeat the capture in airplane mode to check the offline path.
