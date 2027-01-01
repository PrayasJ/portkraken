#!/usr/bin/env bash
# PortKraken's own, not from amphora-engine: builds only Wine's ntdll (ntdll.so, and ntdll.dll for ARM64 and
# ARM64EC in one file)
# on this machine, without BuildStream, to try a fix on a device. Not a release path.
#   WINE_SRC          a checkout of the Wine commit named in docs/ENGINE.md
#   LLVM_MINGW_ROOT   the compiler named there
#   ANDROID_NDK_HOME  NDK r29
#   OUT               where to build
set -euo pipefail
: "${WINE_SRC:?}" "${LLVM_MINGW_ROOT:?}" "${ANDROID_NDK_HOME:?}" "${OUT:?}"
mkdir -p "$OUT/tools" "$OUT/wine"
cd "$WINE_SRC"
if [ ! -x configure ] || [ ! -f include/wine/server_protocol.h.made ]; then
  autoreconf -fi && rm -rf autom4te.cache
  tools/make_requests && tools/make_specfiles && (dlls/winevulkan/make_vulkan || true)
  touch include/wine/server_protocol.h.made
fi
off=(--without-x --without-freetype --without-gstreamer --without-wayland --without-pulse --without-alsa
     --without-sdl --without-gnutls --without-ffmpeg --without-fontconfig --disable-tests)
if [ ! -f "$OUT/tools/Makefile" ]; then
  (cd "$OUT/tools" && "$WINE_SRC/configure" --enable-win64 --without-vulkan "${off[@]}")
fi
make -s -C "$OUT/tools" -j"$(nproc)" __tooldeps__
if [ ! -f "$OUT/wine/Makefile" ]; then
  bin="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
  (cd "$OUT/wine" && PATH="$LLVM_MINGW_ROOT/bin:$bin:$PATH" \
    CC="$bin/clang --target=aarch64-linux-android30" CXX="$bin/clang++ --target=aarch64-linux-android30" \
    AR="$bin/llvm-ar" RANLIB="$bin/llvm-ranlib" CFLAGS="-O2 -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES" LDFLAGS="-Wl,-z,max-page-size=16384" CROSSCFLAGS="-O2 -g" \
    "$WINE_SRC/configure" --host=aarch64-linux-android30 --enable-archs=arm64ec,aarch64 --with-mingw=clang \
    --prefix=/opt/wine --exec-prefix=/opt/wine --enable-wineandroid_drv --with-wine-tools=../tools --disable-win16 --disable-amd_ags_x64 --without-unwind --without-vulkan "${off[@]}")
fi
PATH="$LLVM_MINGW_ROOT/bin:$PATH" make -C "$OUT/wine" -j"$(nproc)" dlls/ntdll/ntdll.so dlls/ntdll/aarch64-windows/ntdll.dll
ls -l "$OUT/wine/dlls/ntdll/ntdll.so" "$OUT/wine/dlls/ntdll/aarch64-windows/ntdll.dll"
