# The engine

PC games run on the runtime built by
[amphora-engine](https://github.com/amphora-dev/amphora-engine) (Apache-2.0). We keep a copy of its build recipes in this project, with our own changes as patches. The recipes are copied; this records where we start from.

## Starting point

| Part | Source | Version |
|---|---|---|
| Build recipes | `amphora-dev/amphora-engine` | `05aafb86351be35b8926963d55d427e0f5b44095` (2026-12-04) |
| Wine (Proton 11) | `amphora-dev/proton-wine`, branch `amphora/exp-11.0-20261123b` | `ef4ea8d32f17a30949a59df1d9bc826ae853fd27` |
| Toolchain and SDK | `amphora-dev/buildstream-sdk` | `57e13bcd17040d04b0f886f3d7abb738bddf52a0` |
| Compiler for Windows parts | `mstorsjo/llvm-mingw` | `20260721` |
| FEX | pinned by the recipes | `727948a` |
| DXVK / vkd3d-proton | pinned by the recipes | `9e57fa0` / `30b0eb9` |
| Mesa Turnip | pinned by the recipes | 26.3.1 |

The runtime the app downloads is named in `wine/src/main/assets/amphora/recipe.json`.

## The published runtime

`engine-1`, a pre-release of this repository, is upstream's runtime with six files
replaced: `wineserver`, `ntdll.so`, `wineandroid.so`, both `kernelbase.dll` and the ARM64
`ntdll.dll`. They were built on a development machine with the NDK and llvm-mingw, not
with BuildStream, so fewer optional features are configured than in upstream's build, and
the build machine's folder names in them are overwritten with `/portkraken//`.

It keeps upstream's runtime name, so each game's Windows, which links into it, takes the
new files without being rebuilt (`RuntimeInstaller` keeps `wine.inf`'s time). A later one
that changes more than Wine's binaries should take a new name.

## Taking later versions

1. Compare upstream with the version above: `git log <version>..<branch>`, or GitHub's
   compare view.
2. Keep the copied files unchanged where possible. A change of ours is a patch file, or
   is listed here, so that an update can be applied over it.
3. After an update, check that each patch still applies, rebuild, test on a device, and
   write the new versions into the table.

Wine fixes that may matter to us are also in upstream Wine, in
`dlls/ntdll/signal_arm64ec.c`.

## Our changes

The recipes are in `engine/`, copied from the commit above.

- Wine changes are patch files in `engine/elements/wine/patches/`, listed in
  `engine/elements/wine/wine.bst`:
  - `keep-callers-context-tail.patch`: converting ARM64 registers to an x64 record
    cleared the whole record. A Free Pascal DLL (Wand's assembler) passes one whose end
    overlaps live stack, so it jumped to address 0 while unwinding. Only the register
    part is cleared now.
  - `rockstar-launcher-window.patch`: Rockstar's launcher drew its window from a second
    process and stayed white. `kernelbase` now starts `SocialClubHelper.exe` with the
    GPU drawing off and in one process (switches from Bridgeplay, PR 2114).
  - `rest-in-waiting-loops.patch`: a thread that only asks for a pause of zero, over and
    over for 4 ms, now rests 100 us each time, so waiting no longer keeps a core busy
    (100% to about 18% in a test loop on a tablet; waking about 0.1 ms later). The idea is
    DroidDeck-Proton's; the code is ours. Not in the published runtime yet.
  - `write-into-translated-code.patch`: FEX keeps code it has translated read-only, so
    the wineserver's write into another process failed there and Ubisoft's launcher
    could not set its hooks. It now writes through `/proc/<pid>/mem` then.
  - `read-only-pages-without-forced-exec.patch`: for a program without NX compatibility Wine
    makes readable pages executable too, which Android refuses (execmod) on a written file
    page. Protecting such a page then failed, and Ubisoft's library did not load in
    Assassin's Creed II. It now applies the protection without the added permission.
  - `draw-into-another-process-window.patch`: a browser's drawing process got no surface for
    a window of another process, so Ubisoft's launcher stayed white. It gets one now.
  - `ubisoft-launcher-frames.patch`: Ubisoft's launcher stopped showing new frames after a
    while. `kernelbase` starts `UplayWebCore.exe` without DirectComposition and GPU vsync.
  - All of them are in the published runtime `engine-1` (below).
- FEX (MIT) changes are patch files in `engine/elements/fex/patches/`, listed in
  `engine/elements/fex/fex.bst` beside upstream's own two (none of ours yet).
- `engine/dev-ntdll.sh`, ours: builds only Wine's `ntdll.dll` on this machine, to try a
  fix on a device.
