# Wine for Android

The code in this folder is modified from [Amphora](https://github.com/amphora-dev/amphora) 0.1.3 (commit `df61e99`), under the Apache License 2.0 ([LICENSE](LICENSE)).

What was changed:

- Its `sdk` and `ui` modules are one module here, for Android 8 and later (the engine itself needs Android 12).
- PortKraken's logo, name, colours and letters on the session's screens; English only.
- Sending shader caches to a server, and getting them from one, was removed.
- Windows can be set up before the first game starts.
- One instruction of the downloaded engine's display driver (`wineandroid.so`, part of Wine, LGPL-2.1 or later) is corrected on the device, so that games don't freeze. `EngineRepair.kt` says what, why, and the same change in Wine's source ([dlls/wineandroid.drv/vulkan.c](https://github.com/amphora-dev/proton-wine/blob/ef4ea8d32f17/dlls/wineandroid.drv/vulkan.c)).
- Several controllers keep their places as players, in an order the player sets.
- On Adreno 7xx, a newer graphics driver than the engine's own is used (below).
- A game's finished pictures can be enlarged sharply, evenly spaced, and have one made up between every two (`src/main/cpp`). For that the downloaded display driver is given our functions for handing pictures to Android; its file stays as it is.
- The choices made in the session's menu (FPS display, scaling, on-screen buttons) are remembered.
- The session's menu fills the screen, with resume and quit first, and the colours are PortKraken's (`SessionOverlay.kt`, `Color.kt`).
- The starting screen shows the game's art behind a turning ring of light round the mark (`SessionOverlay.kt`).
- The looks of the on-screen controller can be drawn outside a game, in their own colours (`PadTheme.kt`).
- The player can turn off controllers shaking (`PadBook.kt`, `SessionGamepad.kt`).
- A session notices when Android's limits on child processes end one of its processes, and says so when it ends (`ChildWatch.kt`, `SessionHost.kt`, `SessionController.kt`, `Session.kt`).

The engine is not part of the app. It is downloaded once, from [Amphora's releases](https://github.com/amphora-dev/amphora-engine/releases), and checked against the SHA-256 in `recipe.json`. It contains, among others:

| Part | License |
|---|---|
| [Wine](https://www.winehq.org) and [Proton](https://github.com/ValveSoftware/Proton) | LGPL-2.1 or later; Proton's own parts BSD-3-Clause |
| [FEX](https://github.com/FEX-Emu/FEX) | MIT |
| [DXVK](https://github.com/doitsujin/dxvk) | zlib |
| [vkd3d-proton](https://github.com/HansKristian-Work/vkd3d-proton) | LGPL-2.1 |
| [Mesa](https://www.mesa3d.org) (Turnip, Zink) | MIT |
| [Fossilize](https://github.com/ValveSoftware/Fossilize) | MIT |

The app itself brings [Mesa](https://www.mesa3d.org) 26.3.3's Turnip (`src/main/assets/amphora/turnip-26.3.3.so.xz`, MIT and others, see [Mesa's licences](https://docs.mesa3d.org/license.html)). It is built by `tools/turnip/build.sh` from Mesa's unchanged release and the two patches beside it, which are, like `turnip.sh`, from [Amphora's engine](https://github.com/amphora-dev/amphora-engine).

Some older games get parts of Microsoft's DirectX package of February 2010, from the [Internet Archive](https://web.archive.org), and NVIDIA's PhysX System Software 9.23.1019, from [NVIDIA](https://www.nvidia.com). PortKraken doesn't contain them: the device downloads them when a game needs them, and they stay under their makers' terms.

Games made with .NET also get [Wine Mono](https://github.com/wine-mono/wine-mono) 10.4.1, downloaded from [WineHQ](https://dl.winehq.org/wine/wine-mono/10.4.1/) and checked against the SHA-256 in `pc-parts.json` (MIT, LGPL-2.1 and others; see its `COPYING`).

[JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) is under the SIL Open Font License 1.1.

Sharp upscaling is [Snapdragon Game Super Resolution 1](https://github.com/SnapdragonGameStudios/snapdragon-gsr) (`src/main/cpp/sgsr1.h`), copyright (c) 2025 Qualcomm Innovation Center, Inc., under the [BSD 3-Clause License](src/main/assets/licenses/snapdragon-gsr.txt). Frame generation is an ability of the device's own graphics driver ([GL_QCOM_frame_extrapolation](https://registry.khronos.org/OpenGL/extensions/QCOM/QCOM_frame_extrapolation.txt)); nothing of Qualcomm's is in the app for it.
