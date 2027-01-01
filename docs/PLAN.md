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

## Asked for on Reddit (the 1.7.2 announcement threads)

- [ ] Rockstar and other launchers. Promised in a reply for the next release (asked about Red Dead Redemption 2).
- [ ] Steam saves for native ports: see the PC copy's cloud saves in a port.
- [x] Port downloads stalling with the screen off (fixed, not tried on a device with a real download).
- [x] A filter or tag for games that use two screens: already in the app.
- [x] A VirusTotal link in the README, with the next release's APK (1.7.3). Update it with each release.
- [ ] Try Monster Hunter Rise, Final Fantasy XIII-2 and Visions of Mana.

## Open problems

- Wand's cheats with Blasphemous: the trainer now loads and the game runs on a test build. Still to do: check a cheat takes effect in play; publish an engine build with the Wine patch (docs/ENGINE.md), without which the app's runtime still crashes; find why FEX's default checking (`mtrack`) kills a thread while Wand's plugin loads, so that cheat launches need not use `full`, which is slower.
