#!/usr/bin/env bash
# Builds the on-phone speech engine (tinyasr, Apache-2.0) and fetches its Hindi model. Run before gradle.
set -euo pipefail
cd "$(dirname "$0")/.."
REV=${TINYASR_REV:?}
NDK=${ANDROID_NDK_LATEST_HOME:-$ANDROID_NDK_HOME}
BIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
src=$(mktemp -d)
git -C "$src" init -q
git -C "$src" fetch -q --depth 1 https://github.com/dkaraush/tinyasr.git "$REV"
git -C "$src" checkout -q FETCH_HEAD
mkdir -p app/src/main/assets/asr
gunzip -c "$src/models/hi-mr-ur.tzf.gz" > app/src/main/assets/asr/hi.tzf
gunzip -c "$src/models/silero_vad.onnx.gz" > app/src/main/assets/asr/vad.onnx
for pair in aarch64-linux-android:arm64-v8a x86_64-linux-android:x86_64; do
  target=${pair%:*} abi=${pair#*:}
  rustup target add "$target"
  (cd "$src" && cargo build --release --features c-api --target "$target")
  mkdir -p "app/src/main/jniLibs/$abi"
  "$BIN/${target}26-clang" -O2 -shared -fPIC app/src/main/cpp/asr.c -I"$src/include" "$src/target/$target/release/libtinyasr.a" \
    -lm -ldl -llog -Wl,-z,max-page-size=16384 -o "app/src/main/jniLibs/$abi/libwisprasr.so"
  "$BIN/llvm-strip" "app/src/main/jniLibs/$abi/libwisprasr.so"
done
