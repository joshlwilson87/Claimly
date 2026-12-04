#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt core/ClaimService.kt data/{Ledger,LedgerCodec,EncryptedStorage,PrivateConfiguration,PrivateConfigurationTest,FullBackup}.kt export/{ExportPlanner,XlsxWriter}.kt -include-runtime -d "$work/config.jar"
java -jar "$work/config.jar"
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt data/{Ledger,ReviewedInvoiceTest}.kt -include-runtime -d "$work/review.jar"
java -jar "$work/review.jar"
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt \
  data/{Ledger,LedgerCodec,EncryptedStorage,FullBackup,Restore,GenerationRestore,RestoreActivation,BackupCollection,FullBackupTest,GenerationRestoreTest,RestoreActivationTest,BackupCollectionTest}.kt \
  -include-runtime -d "$work/backup.jar"
for suite in FullBackupTest GenerationRestoreTest RestoreActivationTest BackupCollectionTest; do
  java -cp "$work/backup.jar" "au.org.claimly.data.${suite}Kt"
done
receipt_sources=documents/src/main/kotlin/au/org/claimly/documents
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt \
  data/{Ledger,LedgerCodec,EncryptedStorage,FullBackup,Restore,CodecTest,LedgerTest}.kt \
  "$receipt_sources"/{ReceiptParser,ReceiptIntelligence,SectionOverlap,MaskGeometry,RasterPdfWriter,DocumentLimits,TemporaryDocuments,ReadingOrder,EmbeddedTextPolicy,RenderSizing,ReceiptTiles,RegionOcrPlan}.kt \
  documents/tests/{ParserTest,Revision*Test,SmartReceiptTest}.kt \
  -include-runtime -d "$work/smart-receipt.jar"
java -cp "$work/smart-receipt.jar" au.org.claimly.documents.SmartReceiptTestKt
java -cp "$work/smart-receipt.jar" au.org.claimly.data.CodecTestKt
java -cp "$work/smart-receipt.jar" au.org.claimly.data.LedgerTestKt
java -cp "$work/smart-receipt.jar" ParserTestKt
