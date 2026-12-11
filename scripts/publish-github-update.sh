#!/usr/bin/env bash
set -euo pipefail
apk="${1:?APK required}"
version="${2:?Version required}"
repo="joshlwilson87/Claimly"
tag="claimly-updates"
[[ "${GITHUB_REPOSITORY:-}" == "$repo" ]]
[[ "$version" =~ ^[0-9]+$ && "$version" -gt 11 ]]
size="$(wc -c < "$apk" | tr -d ' ')"
[[ "$size" -gt 0 && "$size" -le 157286400 ]]
hash="$(sha256sum "$apk" | cut -d' ' -f1)"
key="claimly-${version}-${hash}.apk"
base="https://github.com/$repo/releases/download/$tag"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
if ! gh release view "$tag" --repo "$repo" >/dev/null 2>&1; then
  gh release create "$tag" --repo "$repo" --target "$GITHUB_SHA" --title "Claimly signed updates" --notes "Verified signed APKs and update metadata."
fi
assets="$(gh release view "$tag" --repo "$repo" --json assets --jq '.assets[].name')"
if grep -Fxq latest.json <<< "$assets"; then
  gh release download "$tag" --repo "$repo" --pattern latest.json --dir "$tmp"
  jq -e --argjson version "$version" '.schema == 1 and (.versionCode | type == "number") and .versionCode < $version' "$tmp/latest.json" >/dev/null
fi
cp "$apk" "$tmp/$key"
gh release upload "$tag" "$tmp/$key" --repo "$repo"
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --max-time 180 --max-filesize "$size" "$base/$key" -o "$tmp/served.apk"
[[ "$(wc -c < "$tmp/served.apk" | tr -d ' ')" == "$size" ]]
[[ "$(sha256sum "$tmp/served.apk" | cut -d' ' -f1)" == "$hash" ]]
jq -n --argjson version "$version" --argjson size "$size" --arg hash "$hash" --arg url "$base/$key" '{schema:1,versionCode:$version,bytes:$size,sha256:$hash,apkUrl:$url}' > "$tmp/latest.json"
gh release upload "$tag" "$tmp/latest.json" --clobber --repo "$repo"
