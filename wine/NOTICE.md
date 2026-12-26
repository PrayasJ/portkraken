# Wine for Android

The code in this folder is modified from [Amphora](https://github.com/amphora-dev/amphora) 0.1.3 (commit `df61e99`), under the Apache License 2.0 ([LICENSE](LICENSE)).

What was changed:

- Its `sdk` and `ui` modules are one module here, for Android 8 and later (the engine itself needs Android 12).
- PortKraken's logo, name, colours and letters on the session's screens; English only.
- Sending shader caches to a server, and getting them from one, was removed.
- Windows can be set up before the first game starts.
- One instruction of the downloaded engine's display driver (`wineandroid.so`, part of Wine, LGPL-2.1 or later) is corrected on the device, so that games don't freeze. `EngineRepair.kt` says what, why, and the same change in Wine's source ([dlls/wineandroid.drv/vulkan.c](https://github.com/amphora-dev/proton-wine/blob/ef4ea8d32f17/dlls/wineandroid.drv/vulkan.c)).
- The choices made in the session's menu (FPS display, scaling, on-screen buttons) are remembered.

The engine is not part of the app. It is downloaded once, from [Amphora's releases](https://github.com/amphora-dev/amphora-engine/releases), and checked against the SHA-256 in `recipe.json`. It contains, among others:

| Part | License |
|---|---|
| [Wine](https://www.winehq.org) and [Proton](https://github.com/ValveSoftware/Proton) | LGPL-2.1 or later; Proton's own parts BSD-3-Clause |
| [FEX](https://github.com/FEX-Emu/FEX) | MIT |
| [DXVK](https://github.com/doitsujin/dxvk) | zlib |
| [vkd3d-proton](https://github.com/HansKristian-Work/vkd3d-proton) | LGPL-2.1 |
| [Mesa](https://www.mesa3d.org) (Turnip, Zink) | MIT |
| [Fossilize](https://github.com/ValveSoftware/Fossilize) | MIT |

Games made with .NET also get [Wine Mono](https://github.com/wine-mono/wine-mono) 10.4.1, downloaded from [WineHQ](https://dl.winehq.org/wine/wine-mono/10.4.1/) and checked against the SHA-256 in `pc-parts.json` (MIT, LGPL-2.1 and others; see its `COPYING`).

[JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) is under the SIL Open Font License 1.1.
