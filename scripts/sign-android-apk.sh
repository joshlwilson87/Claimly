#!/usr/bin/env bash
set -euo pipefail

unsigned_apk="${1:?Usage: sign-android-apk.sh UNSIGNED_APK SIGNED_APK}"
signed_apk="${2:?Provide the output APK path}"
: "${CLAIMLY_KEYSTORE:?Provide the keystore path}"
: "${CLAIMLY_KEYSTORE_PASSWORD:?Provide the keystore password through the environment}"
: "${CLAIMLY_SIGNER_SHA256:?Provide the expected SHA-256 signing certificate fingerprint}"
[[ "$CLAIMLY_SIGNER_SHA256" =~ ^[[:xdigit:]]{64}$ ]]

build_tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
aligned_apk="$(mktemp)"
trap 'rm -f "$aligned_apk"' EXIT
"$build_tools/zipalign" -f -P 16 4 "$unsigned_apk" "$aligned_apk"
"$build_tools/apksigner" sign --ks "$CLAIMLY_KEYSTORE" --ks-key-alias claimly \
    --ks-pass env:CLAIMLY_KEYSTORE_PASSWORD --key-pass env:CLAIMLY_KEYSTORE_PASSWORD \
    --v4-signing-enabled false --out "$signed_apk" "$aligned_apk"
actual="$("$build_tools/apksigner" verify --print-certs "$signed_apk" |
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
if [[ "${actual,,}" != "${CLAIMLY_SIGNER_SHA256,,}" ]]; then
    rm -f "$signed_apk"
    echo 'APK signing certificate did not match the pinned fingerprint.' >&2
    exit 1
fi
