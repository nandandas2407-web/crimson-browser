#!/bin/sh
# Cross-compiles the bundled Blood Browser engine worker for Android arm64-v8a (API 28+)
# and places it in android/app/src/main/jniLibs/arm64-v8a/libblood_browser.so.
set -eu

ENGINE_ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
REPO_ROOT=$(CDPATH= cd -- "$ENGINE_ROOT/.." && pwd)
ANDROID_APP="${ANDROID_APP:-$REPO_ROOT/android}"
OUT_DIR="$ANDROID_APP/app/src/main/jniLibs/arm64-v8a"
OUT_BIN="$OUT_DIR/libblood_browser.so"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-/opt/android-sdk}/ndk/28.2.13676358}"

mkdir -p "$OUT_DIR"
export PATH="$HOME/.blood/bin:$PATH"
export ANDROID_NDK_HOME="$NDK"
export BLOOD_CPU="${BLOOD_CPU:-generic}"

cd "$ENGINE_ROOT"
blood build android.main \
    --target android-arm64 \
    --release \
    --opt 3 \
    --emit exe \
    -o "$OUT_BIN"

chmod 755 "$OUT_BIN"
ls -lh "$OUT_BIN"
file "$OUT_BIN"
