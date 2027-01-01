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
  with heat, performance hints, Android's Battery game mode. Still to do: try them with real games (sound
  after a pause, a game with Steam beside it, watts and heat over a long session); measure what the sharp
  upscaling copy and the HUD cost; check that games get the fast cores; bring a paused game back when the
  app is opened from its icon (today only the notification does).
- **Cutscenes and controllers**: fix once there is a game that shows the problem (the engine already has
  FFmpeg and GStreamer).
- **Engine release** with `rest-in-waiting-loops.patch`.

- **Android ending a game's processes**: notice it and tell the player how to lift the child-process limit.
- **Other devices** (only Adreno 7xx and 8xx today): "Try anyway" for Adreno 650 and other 6xx first; then
  Xclipse (RADV-Xclipse), Mali (a wrapper over the phone's driver), PowerVR. Each needs the hardware to test on.
- **Launchers**: check ours against the December Social Club update that broke sign-in for GameNative.

- **ModDB support**
  - "Find mods on ModDB" on a game's page, opening ModDB in the browser.
  - "Open with PortKraken" for a downloaded mod: pick the game, then the existing mod installer adds it.
  - No scraping: ModDB has a bot check, and I found no documented public API.
  - Installer-style mods and full patch packages need to run inside the game's Windows setup.

## Asked for on Reddit (the 1.7.2 announcement threads)

- [ ] Rockstar and other launchers. Promised in a reply for the next release (asked about Red Dead Redemption 2).
- [ ] Steam saves for native ports: see the PC copy's cloud saves in a port.
- [x] Port downloads stalling with the screen off (fixed, not tried on a device with a real download).
- [x] A filter or tag for games that use two screens: already in the app.
- [x] A VirusTotal link in the README, with the next release's APK (1.7.3). Update it with each release.
- [ ] Try Monster Hunter Rise, Final Fantasy XIII-2 and Visions of Mana.

## Open problems

- Wand's cheats with Blasphemous: the trainer now loads and the game runs on a test build. Still to do: check a cheat takes effect in play; publish an engine build with the Wine patch (docs/ENGINE.md), without which the app's runtime still crashes; find why FEX's default checking (`mtrack`) kills a thread while Wand's plugin loads, so that cheat launches need not use `full`, which is slower.
