#!/usr/bin/env bash
set -euo pipefail

apk="${1:?APK required}"
version="${2:?Version code required}"
: "${CLAIMLY_UPDATE_BASE_URL:?HTTPS download base required}"
: "${CLAIMLY_UPDATE_BUCKET:?Bucket required}"
: "${CLAIMLY_UPDATE_S3_ENDPOINT:?S3 API endpoint required}"
[[ "$version" =~ ^[0-9]+$ && "$version" -gt 10 ]]
size="$(wc -c < "$apk" | tr -d ' ')"
[[ "$size" -gt 0 && "$size" -le 157286400 ]]
hash="$(sha256sum "$apk" | cut -d' ' -f1)"
key="claimly-${version}-${hash}.apk"
metadata="$(mktemp)"
trap 'rm -f "$metadata"' EXIT

s3() { aws --endpoint-url "$CLAIMLY_UPDATE_S3_ENDPOINT" s3api "$@"; }
# Refuse to replace a newer or equal feed, including when an old commit is redispatched.
existing="$(s3 list-objects-v2 --bucket "$CLAIMLY_UPDATE_BUCKET" --prefix latest.json \
    --query "Contents[?Key=='latest.json'].Key | [0]" --output text)"
if [[ "$existing" == latest.json ]]; then
    s3 get-object --bucket "$CLAIMLY_UPDATE_BUCKET" --key latest.json "$metadata" >/dev/null
    jq -e --argjson version "$version" '.schema == 1 and (.versionCode | type == "number") and .versionCode < $version' "$metadata" >/dev/null
fi

jq -n --argjson version "$version" --argjson size "$size" \
    --arg hash "$hash" --arg url "${CLAIMLY_UPDATE_BASE_URL%/}/$key" \
    '{schema:1, versionCode:$version, bytes:$size, sha256:$hash, apkUrl:$url}' > "$metadata"
s3 put-object --bucket "$CLAIMLY_UPDATE_BUCKET" --key "$key" --body "$apk" \
    --content-type application/vnd.android.package-archive --cache-control 'public, max-age=31536000, immutable' >/dev/null
# Validate the public URL before advancing the feed. The APK must already be reachable.
read -r served_size served_hash < <(
    curl --fail --silent --show-error --proto '=https' --max-time 180 --max-filesize "$size" \
        "${CLAIMLY_UPDATE_BASE_URL%/}/$key" |
        python3 -c 'import hashlib,sys; h=hashlib.sha256(); n=0
for chunk in iter(lambda:sys.stdin.buffer.read(65536),b""):
    n+=len(chunk); h.update(chunk)
print(n,h.hexdigest())'
)
[[ "$served_size" == "$size" && "$served_hash" == "$hash" ]]
s3 put-object --bucket "$CLAIMLY_UPDATE_BUCKET" --key latest.json --body "$metadata" \
    --content-type application/json --cache-control 'no-store' >/dev/null
