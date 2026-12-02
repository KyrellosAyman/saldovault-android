#!/usr/bin/env bash
set -euo pipefail

pinned_runtime=af4ea6d44ebf23ab6b70b6d698b8bb50d2ec3982
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ndk="$(realpath -- "${1:?expected the Android NDK directory}")"
android_cmake="$(realpath -- "${2:?expected the Android SDK CMake directory}")"
output="$(realpath -m -- "${3:?expected the runtime output directory}")"
build_root="$(mktemp -d)"
trap 'rm -rf -- "$build_root"' EXIT

git -C "$build_root" init --quiet
git -C "$build_root" fetch --no-tags --depth 1 https://github.com/handy-computer/transcribe.cpp.git "$pinned_runtime"
git -C "$build_root" checkout --quiet --detach FETCH_HEAD
test "$(git -C "$build_root" rev-parse HEAD)" = "$pinned_runtime"
git -C "$build_root" apply --check "$script_dir/native.patch"
git -C "$build_root" apply "$script_dir/native.patch"
g++ -std=c++17 -Wall -Wextra -Werror "$script_dir/beam_smoke.cpp" \
    -I "$build_root/src/arch/cohere" -o "$build_root/beam-smoke"
"$build_root/beam-smoke"

cat >> "$build_root/CMakeLists.txt" <<'CMAKE'

# SaldoVault JNI target
include("${SALDOVAULT_SAWT_TARGET}")
CMAKE

for abi in arm64-v8a x86_64; do
    destination="$output/$abi"
    mkdir -p -- "$destination"
    "$android_cmake/bin/cmake" -S "$build_root" -B "$build_root/build-$abi" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$android_cmake/bin/ninja" \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DCMAKE_BUILD_TYPE=Release -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-28 \
        -DANDROID_STL=c++_static -DGGML_NATIVE=OFF \
        -DGGML_AVX=OFF -DGGML_AVX2=OFF -DGGML_F16C=OFF -DGGML_FMA=OFF -DGGML_BMI2=OFF -DGGML_AVX512=OFF \
        -DTRANSCRIBE_BUILD_TESTS=OFF -DTRANSCRIBE_BUILD_EXAMPLES=OFF -DTRANSCRIBE_BUILD_TOOLS=OFF \
        -DSALDOVAULT_SAWT_TARGET="$script_dir/stage_sawt_android.cmake" \
        -DSALDOVAULT_SAWT_BRIDGE="$script_dir/sawt_jni.cpp"
    "$android_cmake/bin/cmake" --build "$build_root/build-$abi" --target vaultsawt --parallel 4
    llvm="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
    "$llvm/llvm-strip" --strip-unneeded -o "$destination/libvaultsawt.so" "$build_root/build-$abi/libvaultsawt.so"
    "$llvm/llvm-readelf" --program-headers "$destination/libvaultsawt.so" |
        awk '$1=="LOAD" { seen++; if ($NF!="0x4000") bad=1 } END { exit !(seen && !bad) }'
done
mkdir -p -- "$output/assets"
cp -- "$build_root/LICENSE" "$output/assets/TRANSCRIBE-LICENSE.txt"
cp -- "$build_root/ggml/LICENSE" "$output/assets/GGML-LICENSE.txt"
