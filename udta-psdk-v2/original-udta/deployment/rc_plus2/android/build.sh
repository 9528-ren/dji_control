#!/usr/bin/env bash
set -euo pipefail
source_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
sdk="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk17}"
tools="$sdk/build-tools/${UDTA_ANDROID_BUILD_TOOLS:-33.0.2}"
platform="$sdk/platforms/android-33/android.jar"
output="${1:-$source_dir/../../../output/deployment/udta-field-vision.apk}"
mkdir -p "$(dirname "$output")"
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
mkdir "$temp/classes" "$temp/dex"
"$JAVA_HOME/bin/javac" --release 8 -cp "$platform" -d "$temp/classes" \
  "$source_dir"/*.java
mapfile -t classes < <(find "$temp/classes" -name '*.class')
"$tools/d8" --min-api 26 --lib "$platform" --output "$temp/dex" "${classes[@]}"
"$tools/aapt2" link -I "$platform" --manifest "$source_dir/AndroidManifest.xml" -o "$temp/unsigned.apk"
zip -q -j "$temp/unsigned.apk" "$temp/dex/classes.dex"
"$tools/zipalign" -f 4 "$temp/unsigned.apk" "$temp/aligned.apk"
key="${UDTA_ANDROID_KEYSTORE:-$HOME/.android/debug.keystore}"
if [[ ! -f "$key" ]]; then
    echo "Android debug signing key missing at $key" >&2
    exit 1
fi
"$tools/apksigner" sign --ks "$key" --ks-pass pass:android --out "$output" "$temp/aligned.apk"
"$tools/apksigner" verify "$output"
printf '%s\n' "$output"
