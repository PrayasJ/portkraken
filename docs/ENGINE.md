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
  - Neither is in a published runtime yet: the app still downloads upstream's.
- FEX (MIT) changes are patch files in `engine/elements/fex/patches/`, listed in
  `engine/elements/fex/fex.bst` beside upstream's own two (none of ours yet).
- `engine/dev-ntdll.sh`, ours: builds only Wine's `ntdll.dll` on this machine, to try a
  fix on a device.
