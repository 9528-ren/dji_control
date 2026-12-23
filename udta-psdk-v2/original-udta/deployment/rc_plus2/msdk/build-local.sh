#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
toolchain="${UDTA_MSDK_TOOLCHAIN:-/tmp/udta-msdk-toolchain}"
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk17}"
export ANDROID_HOME="${UDTA_MSDK_ANDROID_SDK:-$toolchain/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="${UDTA_MSDK_GRADLE_HOME:-$toolchain/gradle-home}"
export UDTA_MSDK_KEY_FILE="${UDTA_MSDK_KEY_FILE:-$HOME/msdk-app-key.txt}"
export UDTA_MSDK_BUILD_DIR="${UDTA_MSDK_BUILD_DIR:-$toolchain/app-out}"
umask 077
test -s "$UDTA_MSDK_KEY_FILE"
"${UDTA_GRADLE:-$toolchain/gradle-8.9/bin/gradle}" -p "$here" \
  --project-cache-dir "$toolchain/project-cache" --no-daemon --console=plain assembleDebug
