#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

next_code="${1:?Usage: build-android-upgrade-pair.sh NEXT_VERSION_CODE OUTPUT_DIRECTORY}"
output="${2:?Provide an output directory}"
[[ "$next_code" =~ ^[0-9]+$ && "$next_code" -ge 3 && "$next_code" -le 2100000000 ]]
mkdir -p "$output"
for entry in previous next; do
    code="$next_code"
    if [[ "$entry" == previous ]]; then code=$((next_code - 1)); fi
    gradle --no-daemon -PclaimlyVersionCode="$code" :app:assembleDistribution
    cp app/build/outputs/apk/distribution/app-distribution-unsigned.apk "$output/$entry-unsigned.apk"
done
