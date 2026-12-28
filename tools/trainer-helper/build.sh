#!/usr/bin/env bash
# Builds app/src/main/assets/wand/{starter.exe,link.dll} with the NDK's own compiler; the same source gives the same files.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
bin=$sdk/ndk/27.3.13750724/toolchains/llvm/prebuilt/linux-x86_64/bin
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
printf '%s\n' 'LIBRARY kernel32.dll' EXPORTS AssignProcessToJobObject CloseHandle CreateFileA CreateJobObjectW CreateProcessW CreateRemoteThread CreateThread CreateToolhelp32Snapshot \
  DeleteFileA ExitProcess GetCommandLineW GetCurrentProcessId GetExitCodeProcess GetExitCodeThread GetFullPathNameW GetLastError GetModuleFileNameW GetModuleHandleA GetProcAddress \
  LoadLibraryA LoadLibraryW MoveFileExW MultiByteToWideChar OpenProcess Process32First Process32Next QueryInformationJobObject ReadFile ResumeThread SetLastError Sleep VirtualAlloc VirtualAllocEx \
  VirtualProtect WaitForSingleObject WideCharToMultiByte WriteFile WriteProcessMemory CreateFileW > "$work/kernel32.def"
"$bin/llvm-dlltool" -m i386:x86-64 -d "$work/kernel32.def" -l "$work/kernel32.lib"
out=$here/../../app/src/main/assets/wand
one() { # source, result, link options
  "$bin/clang" --target=x86_64-pc-windows-msvc -O2 -ffreestanding -fno-stack-protector -mno-stack-arg-probe -Wall -Wextra -Wno-incompatible-pointer-types -c "$here/$1.c" -o "$work/$1.o"
  "$bin/lld-link" /nologo /Brepro /nodefaultlib "${@:3}" "/out:$work/$2" "$work/$1.o" "$work/kernel32.lib"
  install -m 644 "$work/$2" "$out/$2"
  sha256sum "$out/$2"
}
one starter starter.exe /entry:start /subsystem:windows
one link link.dll /dll /noimplib /entry:DllMain
