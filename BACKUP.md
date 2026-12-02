# Encrypted backup and restore

Open **Settings → Private settings and templates → Encrypted backup**. The same controls appear in private setup on a fresh installation.

- **Create encrypted backup** saves a `.claimly` file through Android's file picker. Use a password of at least 12 characters and keep it separately from the file.
- **Restore encrypted backup** opens a file you select, then asks for its password and explicit confirmation. It replaces the active data set. Create a backup of your current data first if you need to keep it.
- A backup contains saved settings, imported blank templates, reimbursement accounts, reminders, registered receipts and their originals, claims and allocations, and recorded XLSX/PDF exports. It omits unsaved edits, pending imports and temporary share files.
- If device authentication was enabled in the backup, set up compatible device authentication on the destination before restoring. Claimly applies the restored lock setting when the new session opens.

New backups use format v2 with authenticated encryption. The reader also accepts v1 archives, which did not include templates. Backups have a 64 MiB plaintext limit, including templates and documents. A provider may leave an incomplete encrypted file if a save is interrupted.

## Android storage

Restore validates the archive and the ledger, checks templates using the normal importer, and stages a separate Room database and encrypted files under Android's private no-backup directory. The new generation uses the destination's device key. A single authenticated pointer selects the active generation after staging completes. Pending operations from the old session cannot write to the replacement. The previous generation remains on disk for recovery, and there is currently no generation rollback control in the app.

Use synthetic data for early phone testing. Never uninstall an older Claimly installation holding data you need until you have a verified backup from that installation. An older APK without backup support cannot export this archive. The signing workflow changes neither the legacy certificate nor Android's update rules.
