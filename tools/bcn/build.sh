#!/usr/bin/env bash
# Builds the layer that unpacks PC textures on chips that can't read them (Mali, PowerVR),
# wine/src/main/assets/amphora/bcn-VERSION.so.xz, from https://github.com/leegao/bcn_layer (MIT).
#   ANDROID_NDK_HOME=... tools/bcn/build.sh FOLDER
# Only unpacking is built. Packing the textures again (ETC2, ASTC) needs shaders made with slangc, so those are
# left empty here: never set BCN_TRANSCODE_TO_*. The Mali profiler and its download are left out too.
# A new version: change VERSION and COMMIT here, and VERSION and SHA256 in TextureLayer.
set -euo pipefail
COMMIT=68b7292f944a1f6646c0d68687ae33d38f67d399
VERSION=68b7292
: "${ANDROID_NDK_HOME:?}"
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "${1:?a folder to build in}"
work=$(cd "$1" && pwd)
ndk="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

git init -q "$work/src"
cd "$work/src"
git fetch -q --depth 1 https://github.com/leegao/bcn_layer "$COMMIT"
git checkout -q --force FETCH_HEAD
sed -i '/^if(CMAKE_SIZEOF_VOID_P EQUAL 8$/,/^endif()$/d' CMakeLists.txt
cp "$here/android_entry.cpp" src/
for shader in etc2_encode astc_encoder astc_encoder_debug analyze_astc_parameters; do
    printf '#version 450\nlayout(local_size_x = 1) in;\nvoid main() {}\n' > "src/$shader.comp"
done
PATH="$ANDROID_NDK_HOME/shader-tools/linux-x86_64:$PATH" cmake -B build -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=31 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DFORCE_GLSL=ON \
    -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 >/dev/null
PATH="$ANDROID_NDK_HOME/shader-tools/linux-x86_64:$PATH" cmake --build build >/dev/null
"$ndk/llvm-strip" --strip-unneeded -o "$work/layer.so" build/libbcn_layer.so
sha256sum "$work/layer.so"
rm -f "$here"/../../wine/src/main/assets/amphora/bcn-*.so.xz
xz -9e -c "$work/layer.so" > "$here/../../wine/src/main/assets/amphora/bcn-$VERSION.so.xz"
