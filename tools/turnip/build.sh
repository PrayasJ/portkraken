#!/usr/bin/env bash
# Builds the graphics driver the app brings, wine/src/main/assets/amphora/turnip-VERSION.so.xz.
#   ANDROID_NDK_HOME=... tools/turnip/build.sh FOLDER
# FOLDER gets the sources and the build (about 3 GB). Needs python3-venv, bison, flex, glslang and a C++ compiler.
# turnip.sh and the patches are Amphora's (https://github.com/amphora-dev/amphora-engine), unchanged but for PATH.
# A new version: change VERSION and SOURCE here, and VERSION and SHA256 in EngineDriver.kt.
set -euo pipefail
VERSION=26.3.3
SOURCE=36d5dd6f96244ceb3ab27e93cd20da63c8c57800151d032955d4d7adc81df025
: "${ANDROID_NDK_HOME:?}"
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "${1:?a folder to build in}"
work=$(cd "$1" && pwd)

curl -sSfL -o "$work/mesa.tar.xz" "https://archive.mesa3d.org/mesa-$VERSION.tar.xz"
echo "$SOURCE  $work/mesa.tar.xz" | sha256sum -c
python3 -m venv "$work/venv"
"$work/venv/bin/pip" -q install meson mako pyyaml packaging
mkdir "$work/src"
tar xJf "$work/mesa.tar.xz" -C "$work/src" --strip-components=1
cd "$work/src"
mkdir -p .bst/patches
for patch in "$here"/*.patch; do patch -p1 --forward < "$patch"; cp "$patch" .bst/patches/; done
sed "s#^export PATH=.*#export PATH='$work/venv/bin:/usr/local/bin:/usr/bin:/bin'#" "$here/turnip.sh" > "$work/turnip.sh"
export TURNIP_PREFIX=/opt/turnip MESA_VERSION=$VERSION TARGET_TRIPLE=aarch64-linux-android31 INSTALL_ROOT="$work/out" JOBS="${JOBS:-6}"
bash "$work/turnip.sh" build
bash "$work/turnip.sh" install
"$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip --strip-unneeded -o "$work/driver.so" "$work/out/opt/turnip/lib/libvulkan_freedreno.so"
sha256sum "$work/driver.so"
rm -f "$here"/../../wine/src/main/assets/amphora/turnip-*.so.xz
xz -9e -c "$work/driver.so" > "$here/../../wine/src/main/assets/amphora/turnip-$VERSION.so.xz"
