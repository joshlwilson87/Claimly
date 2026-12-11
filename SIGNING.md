# Claimly APK signing

Use the **Signed Claimly APK** workflow on `prototype/r13` for distributable ZIPs. It keeps the prototype package ID `au.org.claimly.prototype`, assigns an increasing version code from the workflow run number, verifies the signing certificate, and publishes the ZIP after an in-place upgrade test. The verification workflow uses disposable keys for its emulator tests.

## One-time owner setup

Run these commands on your own computer from a private directory outside the repository. You need JDK 17 and an authenticated GitHub CLI with permission to manage this repository's Actions secrets and variables.

```bash
umask 077
repo=joshlwilson87/Claimly
keytool -genkeypair -storetype PKCS12 -keystore claimly-signing.p12 \
  -alias claimly -keyalg RSA -keysize 3072 -validity 12000 \
  -dname "CN=Claimly Android APK"

base64 < claimly-signing.p12 | tr -d '\n' |
  gh secret set CLAIMLY_KEYSTORE_BASE64 --repo "$repo"
gh secret set CLAIMLY_KEYSTORE_PASSWORD --repo "$repo"

fingerprint="$(keytool -exportcert -keystore claimly-signing.p12 -alias claimly |
  openssl dgst -sha256 | awk '{print $NF}')"
gh variable set CLAIMLY_SIGNER_SHA256 --repo "$repo" --body "$fingerprint"

gh workflow run distributable-android.yml --repo "$repo" --ref prototype/r13
```

Use the same password for the keystore and private key. Enter it at the interactive prompts. Keep an offline copy of the original keystore and retain the password separately in a password manager. The base64 secret contains the keystore and needs the same protections as the file.

You can also configure the two repository secrets and the fingerprint variable under **Settings → Secrets and variables → Actions**. Manual dispatch is under **Actions → Signed Claimly APK → Run workflow**. Use a fresh dispatch for each distribution build so it receives a new version code.

## First installation with the permanent key

Android requires the installed package to have a compatible signing certificate. Old prototype APKs used runner-generated debug keys. The first permanently signed APK requires a fresh installation on a device carrying one of those builds, and uninstalling deletes that installation's local data. Keep the old installation on any phone with data you need until an encrypted backup and restore path is available. Subsequent APKs from the signing workflow can update in place.

## Next work

The backup code already encrypts portable snapshots and validates their ledger. The Android integration needs to capture a consistent snapshot of the live ledger, private settings, reminders and documents. Restore should stage an isolated generation and switch it atomically after stopping writers. Verify a round trip and rollback on a disposable Android installation before enabling the import action for real data.

Once restore is verified, add an in-app version check against a private update channel. Preserve user confirmation for installation and validate package identity, version and signing certificate before handing an update to Android.

## In-app update feed

Use a dedicated Cloudflare R2 bucket and HTTPS custom domain serving the bucket root. The download host serves only signed APKs and latest.json. The Claimly source repository stays private. APKs on this host are publicly downloadable.

1. In the private source repository, set Actions variables `CLAIMLY_UPDATE_BASE_URL` to the download origin, `CLAIMLY_UPDATE_BUCKET` to the dedicated bucket name and `CLAIMLY_UPDATE_S3_ENDPOINT` to the R2 S3 API endpoint. Configure the download origin to respect the feed's no-store header.
2. Create a bucket-scoped R2 Object Read & Write token. Add its access key and secret as Actions secrets `CLAIMLY_UPDATE_ACCESS_KEY_ID` and `CLAIMLY_UPDATE_SECRET_ACCESS_KEY`. The token stays in Actions. The APK receives the public HTTPS feed address.
3. After Android verification succeeds for the release commit, dispatch Signed Claimly APK on prototype/r13. Supply the signed baseline run when changing the baseline from v10. The workflow checks the upgrade, uploads the manual ZIP, publishes an immutable APK, verifies the bytes served by HTTPS, then advances latest.json. Keep the baseline ZIP available for future verification and retain published APKs for active versions.

Without a configured download origin, signed ZIP distribution and the Settings APK picker remain available. Install the first feed-enabled build manually. Claimly checks after startup and offers verified downloads. Android still asks for installation approval.
