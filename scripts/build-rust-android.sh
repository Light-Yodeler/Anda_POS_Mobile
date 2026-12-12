#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust"
JNI_LIBS_DIR="$ROOT_DIR/android/app/src/main/jniLibs"
UNIFFI_OUT_DIR="$ROOT_DIR/android/app/src/main/java"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  LATEST_NDK="$(ls -d "$ANDROID_HOME/ndk/"* 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$LATEST_NDK" ]]; then
    export ANDROID_NDK_HOME="$LATEST_NDK"
  fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "ERROR: Android NDK not found under $ANDROID_HOME/ndk" >&2
  exit 1
fi

echo "Using ANDROID_NDK_HOME=$ANDROID_NDK_HOME"

cd "$RUST_DIR"

# Build host library first so uniffi-bindgen can inspect symbols and generate Kotlin bindings
cargo build -p anda-pos-core --release
HOST_LIB="$RUST_DIR/target/release/libanda_pos_core.dylib"
if [[ ! -f "$HOST_LIB" ]]; then
  HOST_LIB="$RUST_DIR/target/release/libanda_pos_core.so"
fi

rm -rf "$UNIFFI_OUT_DIR/uniffi"
mkdir -p "$UNIFFI_OUT_DIR" "$JNI_LIBS_DIR"

cargo run -p uniffi-bindgen -- generate \
  --library "$HOST_LIB" \
  --language kotlin \
  --out-dir "$UNIFFI_OUT_DIR"

# Build lightweight ARM32 + ARM64 binaries for SUNMI V2 (Cortex-A53) and modern Android devices
cargo ndk \
  -t armeabi-v7a \
  -t arm64-v8a \
  --platform 24 \
  -o "$JNI_LIBS_DIR" \
  build -p anda-pos-core --release

echo "Built JNI libraries:"
find "$JNI_LIBS_DIR" -name "*.so" -exec ls -lh {} \;

