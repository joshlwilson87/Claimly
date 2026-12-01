#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt core/ClaimService.kt data/{Ledger,LedgerCodec,EncryptedStorage,PrivateConfiguration,PrivateConfigurationTest}.kt export/{ExportPlanner,XlsxWriter}.kt -include-runtime -d "$work/config.jar"
java -jar "$work/config.jar"
kotlinc -language-version 2.0 contracts/*.kt core/Finance.kt data/{Ledger,ReviewedInvoiceTest}.kt -include-runtime -d "$work/review.jar"
java -jar "$work/review.jar"
