# Plan for the next release

Fixes and features are batched; nothing is published until the maintainer says so.

## Done, not released

- Windows helpers are downloaded when needed (needs the `helpers-1` release first, see `RELEASING.md`).
- A game's own `ddraw.dll` is used (Blood Omen's black screen).
- Blasphemous no longer hangs before the title screen.
- Blood Omen (GOG) no longer crashes after Start Game. Cause: it keeps variables in the
  same memory page as its drawing code, and FEX's self-modifying-code checks break that routine. The recipe
  turns `fex.smcChecks` off for this exact `Kain.exe`.
- A "Memory crash fix" switch in each PC game's settings does the same for other games.

## To do

- **ModDB support**
  - "Find mods on ModDB" on a game's page, opening ModDB in the browser.
  - "Open with PortKraken" for a downloaded mod: pick the game, then the existing mod installer adds it.
  - No scraping: ModDB has a bot check, and I found no documented public API.
  - Installer-style mods and full patch packages need to run inside the game's Windows setup.

## Open problems

- Wand's cheats do not work with Blasphemous. Fixed so far: `CELib_x64.dll` (the assembler) was never fetched. Still open: (1) `TrainerLibPlugin_x64.dll` crashes as it loads unless FEX SMC checks are `none` or `full`; (2) after "Assembler loaded" the trainer's Setup() crashes the game ("Exception frame is not in stack limits"), with either SMC mode.
