#!/usr/bin/env bash
# Builds app/src/main/assets/steam/helper.exe with the NDK's own compiler; the same source gives the same file.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
bin=$sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
lib() { printf 'LIBRARY %s.dll\nEXPORTS\n' "$1" > "$work/$1.def"; local name=$1; shift; printf '%s\n' "$@" >> "$work/$name.def"; "$bin/llvm-dlltool" -m i386:x86-64 -d "$work/$name.def" -l "$work/$name.lib"; }
lib kernel32 AssignProcessToJobObject CloseHandle CreateFileA CreateJobObjectW CreateProcessW DeleteFileA ExitProcess GetCommandLineW GetCurrentProcessId GetExitCodeProcess GetLastError GetProcAddress \
  LoadLibraryExA QueryInformationJobObject ReadFile ResumeThread SetDllDirectoryA SetEnvironmentVariableA Sleep WaitForSingleObject WriteFile
lib advapi32 RegCloseKey RegCreateKeyExA RegSetValueExA
"$bin/clang" --target=x86_64-pc-windows-msvc -O2 -ffreestanding -fno-stack-protector -mno-stack-arg-probe -Wall -Wextra -Wno-incompatible-pointer-types -c "$here/helper.c" -o "$work/helper.o"
"$bin/lld-link" /nologo /Brepro /nodefaultlib /entry:start /subsystem:windows "/out:$work/helper.exe" "$work/helper.o" "$work/kernel32.lib" "$work/advapi32.lib"
install -m 644 "$work/helper.exe" "$here/../../app/src/main/assets/steam/helper.exe"
sha256sum "$here/../../app/src/main/assets/steam/helper.exe"
