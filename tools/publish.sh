#!/usr/bin/env bash
set -euo pipefail

apk=${1:?Expected a signed APK path}
sdk_tools="${ANDROID_HOME:?}/build-tools/35.0.0"
version=$(sed -n 's/^name=//p' version.properties)
code=$(sed -n 's/^code=//p' version.properties)
if [[ ! $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ || ! $code =~ ^[1-9][0-9]*$ ]]; then
  echo 'Invalid release version in version.properties' >&2
  exit 1
fi
revision=${GITHUB_SHA:0:8}
tag="v$version"
certificate() {
  "$sdk_tools/apksigner" verify --print-certs "$1" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p'
}

new_certificate=$(certificate "$apk")
if [[ ! $new_certificate =~ ^[a-f0-9]{64}$ ]]; then
  echo 'Could not verify the release signing certificate.' >&2
  exit 1
fi
actual=$("$sdk_tools/aapt" dump badging "$apk" | sed -n '1p')
if [[ "$actual" != *"name='com.topgun1111.chatresume' versionCode='$code' versionName='$version+$revision'"* ]]; then
  echo 'APK identity differs from release metadata' >&2
  exit 1
fi
if gh release view "$tag" >/dev/null 2>&1; then
  echo "Release $tag already exists. Bump the version or inspect the existing draft." >&2
  exit 1
fi

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
gh release list --limit 10 --exclude-drafts --exclude-pre-releases --json tagName --jq '.[].tagName' > "$work/tags"
bases=()
while IFS= read -r previous; do
  if [[ ! $previous =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then continue; fi
  folder="$work/$previous"
  mkdir -p "$folder"
  gh release download "$previous" --pattern 'Chat-Resume.apk' --pattern 'update.json' --dir "$folder"
  if [[ $(certificate "$folder/Chat-Resume.apk") != "$new_certificate" ]]; then
    echo "Signing certificate changed since $previous. Restore the original signing key." >&2
    exit 1
  fi
  old_code=$(jq -er '.versionCode | select(type=="number" and .>0 and floor==.)' "$folder/update.json")
  if (( old_code >= code )) || [[ $(printf '%s\n' "$previous" "$tag" | sort -V | tail -n 1) != "$tag" ]]; then
    echo "Release version and code must advance past $previous (code $old_code)." >&2
    exit 1
  fi
  if [[ "$(sha256sum "$folder/Chat-Resume.apk" | cut -d' ' -f1)" != "$(jq -er '.apk.sha256' "$folder/update.json")" ]]; then
    echo "Could not verify the APK for $previous" >&2
    exit 1
  fi
  bases+=("$old_code:$folder/Chat-Resume.apk")
  if (( ${#bases[@]} == 5 )); then break; fi
done < "$work/tags"

python3 tools/make_update.py "$apk" "$work/assets" "$version+$revision" "$code" "${bases[@]}"
gh release create "$tag" "$work/assets/"* --draft --target "$GITHUB_SHA" --title "Chat Resume $version" \
  --notes "Build $code · commit $GITHUB_SHA. Install Chat-Resume.apk, or check for updates from the installed app."
gh release edit "$tag" --draft=false --latest
