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

- **Heat and performance.** Done: 60 as the usual limit, pause in the background, stepping the limit down
  with heat, performance hints, Android's Battery game mode, and back to the game from the app's icon. Games
  already run on the fast cores. Still to do: try with real games (a game with Steam beside it, heat over a
  long session); measure watts at 60 and 30 and what the sharp upscaling copy and the HUD cost.
- **Cutscenes and controllers**: fix once there is a game that shows the problem (the engine already has
  FFmpeg and GStreamer).
- **Engine release** with `rest-in-waiting-loops.patch`.

- **Android ending a game's processes**: notice it and tell the player how to lift the child-process limit.
- **Our server** (`stats/`, deployed). Install counts and play reports are in. A game's numbers and settings are handed out only once three senders agree. Written and deployed; still to be set up and
  tried on a device (fixes also need the maintainer's signing key):
  1. "Runs on your chip": frame rate and reports from others with the same chip, on a game's page.
  2. Best settings from reports, beside the hand-kept list.
  3. "Didn't work for me", shown to others with that chip.
  4. Problem report from the app, with the last session's log if the player wants, names taken out.
  5. New fixes without a release, signed with a key only the maintainer has.
  6. Announcements in the app.
  7. A copy of port ratings and reports. They still go to Recompa's server, so players keep seeing its numbers.
- **Other devices.** All are let in as untried: Adreno 6xx on the engine's driver; Adreno 5xx, Mali, PowerVR
  and Xclipse on the phone's own, with an older DXVK (DXVK-Sarek) or Wine's own translation (Xclipse keeps DXVK), and on Mali and PowerVR a
  layer that unpacks PC textures.
  Still to do: try any of it on hardware; build DXVK, vkd3d-proton and Mesa's OpenGL for older ARM cores
  (they use ARMv8.2, so 64-bit games can't start on A53/A57/A73); then, as devices show the need,
  RADV-Xclipse, or more of what Mali lacks.
- **Launchers**: check ours against the December Social Club update that broke sign-in for GameNative.

- **ModDB support**
  - "Find mods on ModDB" on a game's page, opening ModDB in the browser.
  - "Open with PortKraken" for a downloaded mod: pick the game, then the existing mod installer adds it.
  - No scraping: ModDB has a bot check, and I found no documented public API.
  - Installer-style mods and full patch packages need to run inside the game's Windows setup.

## From DirectGames (The412Banner/DirectGames, GPL-3.0)

Read from its README, release notes, docs and Amazon code; none of it tried. Check each file's licence and
credit what is taken.

Small and useful first:

- [ ] **Keyboard by itself**: Wine tells the app a text box is in use, and the phone keyboard opens
  (launcher sign-ins).
- [ ] **Mali speed**: they keep graphics buffers in ordinary memory (5 to 71-96 fps reported on Mali-G720);
  check ours.
- [ ] **Smoothness**: show the newest frame at the last moment, choice of CPU cores. (Shaders are already
  recorded and rebuilt before play.)
- [ ] **Per-game fixes**: compare their list from Proton's start script with ours.
- [x] **Logs**: what they strip before sharing is now stripped by ours too (`Redact.kt`). Left out: taking the
  device's own public addresses from Android (ours takes anything shaped like an address), and their strict
  rules for store logs (all GUIDs).

Bigger:

- [ ] **Amazon Games**: sign-in, library, download (SHA-256 checked) and start by fuel.json are written; not
  tried with an account. PC games only, no cloud saves or playtime. Still to do: try it, and Amazon's SDK DLLs in
  the prefix for games that ask for them (FuelPump).
- [ ] **WineDirect**: their Wine display driver (no X11). Looked at: our path already gives a game's
  AHardwareBuffers to SurfaceControl without X11 or a copy (`wine/src/main/cpp/picture.c`), so the driver
  itself is not worth taking. Worth checking in their design (`docs/WINEDIRECT.md`): whether our layers are put
  on screen by the display chip or by the GPU (`dumpsys SurfaceFlinger` with a game running; they hand over
  compressed, already-turned buffers for this), and drawing launcher windows as layers instead of a TextureView.
- [ ] **Mali textures**: MaliBridge shaders (GPL-3.0).
- [ ] **Anti-cheat**: Valve's Easy Anti-Cheat and BattlEye runtimes, unmodified, from the player's Steam
  account; only for games whose developers allow Linux. DirectGames needs an x86-64 Wine for Easy Anti-Cheat
  and limits it to Adreno 600 and newer. First find out whether accounts get banned for it, and tell players
  the risk. Nothing that hides from or fools the anti-cheat.

Later, if asked for: frame generation beyond Snapdragon (ours needs it); .rar mods (.zip and .7z work, and PC games already move to the SD
card); sharing on-screen button layouts.

Not taken: stand-ins that answer in place of a game's launcher.

## Engine updates

From the projects' release notes, January 2027; none built or tried. Rebuild, test on a device, then update
the table in docs/ENGINE.md. FEX and Mesa are in the recipes (January 2027), not yet in a published runtime
or tried on a device.

- [x] **FEX 2612.1** (we pin `727948a`): fixes a hang tied to its disk cache. FEX-2612 drops its Wine
  ARM64EC AVX patch, so check that our Wine pairs with it. Low risk.
- [x] **Mesa Turnip 26.3.3** (we pin 26.3.1): crash and timing fixes, some for Adreno 7xx/8xx. Low risk.
- [ ] **vkd3d-proton 3.2** (we pin `30b0eb9`): large speed gain on Turnip in some cases. Held: Turnip 26.3.3 has
  no descriptor heap support.
- [ ] **DXVK 3.2.1** (we pin `9e57fa0`): fix for Unity games on Turnip. Held for the same reason.

## From GameNative (utkarshdalal/GameNative, GPL-3.0)

From commit titles and fix files, January 2027; none tried on a device. Their Wine is LGPL, their FEX
changes MIT.

- [x] **Per-game fixes**: `pc-settings-gamenative.json` is made by `tools/pc-settings.py --gamenative`.
  Added: Stardew Valley, Moonlighter, Jazz Jackrabbit, Half-Life 2 VR (`TU_DEBUG=nofdm`: Turnip ignores the
  density maps, but still offers the extension); none tried.
- [ ] **Fixes left out**: Final Fantasy XII (needs Microsoft's ucrtbase beside the program, the Wine change
  that uses it, and a byte patch); Forza Horizon 4 (DLL order for one program only, which the engine's
  `WINEDLLOVERRIDES` would override); Trover Saves the Universe (mostly settings of their own engine).
- [ ] **Userspace ntsync** in Wine (GameNative/proton-wine, `proton_11.0-3`): may be faster than fsync. Not taken
  (docs/ENGINE.md).
- [ ] **Case-insensitive lookup shortcut** (same branch): quicker loading. In the recipes; the app still has to
  set `WINE_FS_CASE_INSENSITIVE`.
- [x] **Heap pointer tagging off** in Wine processes (same branch): crashes. In the recipes, not tried.
- [x] **winedmo with FFmpeg on ARM64EC** (same branch): already in our Wine.
- [x] **FEX freeze fixes** (GameNative/FEX, `gamenative`): no heap under the thread-creation lock is in the
  recipes (try against the occasional Rockstar hang); the stale NoExec deadlock does not apply to us.
- [ ] **Red Dead Redemption 2**: their experimental branch `codex/rdr2-network-service-in-process`, far
  behind their main one; a lead only.
- Their list of games that fail (gamenative-compat) is about their app; use it to pick test games.

## From Mac and Linux projects

From READMEs and release notes, January 2027; none tried.

- [x] **"Game won't start?" helper** (first of these): try again with safer settings, one change at a time, and
  keep what works (Madeira has a similar flow). Not tried on a device.
- [x] **Notice when Android kills a game's processes**, with how to lift the limit. Not tried on a device.
- [ ] **Settings tied to the game's version**, so a game update doesn't silently break a fix (CrossOver).
- [ ] **Per-game speed switches** (DXVK `d3d11.relaxedBarriers`, Proton's `PROTON_NO_WRITE_WATCH`): may cause
  graphics faults, so test each game.
- [ ] **Low-latency Vulkan layer** (Korthos-Software/low_latency_layer): not shown to work on Turnip.
- [ ] **Share wine-mono and gecko between games** (Gcenx's Mac builds); first check what we do now.
- Still to read: CrossOver's per-game compatibility database, and the low-latency forks of DXVK and
  vkd3d-proton (netborg-afps).

## Asked for on Reddit (the 1.7.2 announcement threads)

- [ ] Rockstar and other launchers. Promised in a reply for the next release (asked about Red Dead Redemption 2).
- [ ] Steam saves for native ports: see the PC copy's cloud saves in a port.
- [x] Port downloads stalling with the screen off (fixed, not tried on a device with a real download).
- [x] A filter or tag for games that use two screens: already in the app.
- [x] A VirusTotal link in the README, with the next release's APK (1.7.3). Update it with each release.
- [ ] Try Monster Hunter Rise, Final Fantasy XIII-2 and Visions of Mana.

## Open problems

- Wand's cheats with Blasphemous: the trainer now loads and the game runs on a test build. A cheat takes effect in play (January 2027). Still to do: publish an engine build with the Wine patch (docs/ENGINE.md), without which the app's runtime still crashes; find why FEX's default checking (`mtrack`) kills a thread while Wand's plugin loads, so that cheat launches need not use `full`, which is slower.
