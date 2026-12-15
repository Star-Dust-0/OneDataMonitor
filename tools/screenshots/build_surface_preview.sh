#!/usr/bin/env bash
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)"
bt="$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
api="$(find "$ANDROID_HOME/platforms" -name android.jar | sort -V | tail -1)"
work="$(mktemp -d)"
mkdir -p "$work/classes" "$work/dex"
javac --release 8 -cp "$api" -d "$work/classes" "$src/SurfacePreview.java"
"$bt/d8" --lib "$api" --min-api 23 --output "$work/dex" "$work/classes/com/onedatamonitor/capture/SurfacePreview.class"
"$bt/aapt2" link --manifest "$src/surface-preview-manifest.xml" -I "$api" \
  --min-sdk-version 23 --target-sdk-version 34 -o "$work/unsigned.apk"
zip -j "$work/unsigned.apk" "$work/dex/classes.dex"
"$bt/zipalign" -p 4 "$work/unsigned.apk" "$work/aligned.apk"
"$bt/apksigner" sign --ks "${CI_DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}" --ks-pass pass:android \
  --ks-key-alias androiddebugkey --key-pass pass:android --out "$work/surface-preview.apk" "$work/aligned.apk"
for apk in app-debug.apk "$work/surface-preview.apk"; do
  "$bt/apksigner" verify --print-certs "$apk" | sed -nE 's/^.*certificate SHA-256 digest: ([[:xdigit:]]{64})[[:space:]]*$/\1/p' | sort -u > "$work/$(basename "$apk").cert"
  test "$(wc -l < "$work/$(basename "$apk").cert")" -eq 1
done
cmp "$work/app-debug.apk.cert" "$work/surface-preview.apk.cert"
cp "$work/surface-preview.apk" surface-preview.apk
