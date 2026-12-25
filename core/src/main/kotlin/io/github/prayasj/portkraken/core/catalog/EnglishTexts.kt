package io.github.prayasj.portkraken.core.catalog

import java.security.MessageDigest

/**
 * English for the few texts the catalog publishes only in Spanish, by the SHA-1 of the text: one that
 * changes in the catalog no longer matches, and is shown as it comes instead of with old words.
 */
internal object EnglishTexts {
    private val texts = mapOf(
        "d714daee925fe836d496179c8bc937b444f757d1" to
            "This version uses the Switch game: you need a dump of your own copy of *Super Mario 3D World + Bowser's Fury*, version 1.0.0 (the one on the cartridge) or 1.2.2 (updated), taken from your console with your own keys. The first time you prepare the game it is recompiled from your files; follow the steps in the app.\nNever use copies, keys, or files from others.\n",
        "3a09c4649c56306c213dfdc3d365801e5d1a431d" to
            "You need your own decrypted dump of **The Legend of Zelda: A Link Between Worlds**, US or European (`.3ds`, `.cci`, `.cxi` or `.zcci`); the Japanese one doesn't work yet. The Android app can't generate the native code: do it once on a PC with the Windows, Linux or macOS version (GAME tab, choose your dump and press **Build for Android**). Copy the dump and the `recomp-android` folder the PC creates to your phone (over USB or any way you like), open the app and choose them in its GAME tab. If you update the app and it says the code was generated for another version, generate it again on the PC.\nNever use copies, keys, or files from others.\n",
        "fd4acf24b3dba2c9a14d6d507b364d37f414ab76" to
            "This version imports the game on the phone. Put these in one folder (for example `Download/Castlevania`): the NSP of the base game (`0100BA4026E94000`, version v0), the NSP of the update (`0100BA4026E94800`, version v131072), and `prod.keys` and `title.keys` from your own console.\nOpen the app, tap **Importar o jogo → Escolher a pasta** and choose that folder. You need about 4 GB free; you can delete the NSPs afterwards.\nNever use copies, keys, or files from others.\n",
        "a2874f2f664ac10a24d62b5e139399e42904eb75" to
            "Copy the WADs of your games to the phone (for example `DOOM.WAD` or `DOOM2.WAD`) and choose them from the port's launcher.\n",
        "e980ded68c290d56d352e8abcb6e47ac6cf66ff4" to
            "Copy `daytona.zip` and `model1io.zip` (for MAME 0.289, not unzipped) to any folder on the phone, for example Downloads. When you open it for the first time it asks for access to all files to find them. It needs Vulkan.\n",
        "f0e1c34de335ec91221540684f1cc58dd1f74257" to
            "This version is built on a PC: download the project's builder and give it your Xbox 360 copy of *Lightning Returns* (`.iso`, an extracted folder, or the copy from a USB drive of the console, without the update). You can also add the PS3 disc (`BLUS31311`), the Steam version and the 360 DLC.\nWith the phone connected over USB and USB debugging on, the builder installs the game on it.\nNever use copies, keys, or files from others.\n",
        "53e6fb79c3da86b68938ff1a46e58eb89a06a6a2" to
            "This version uses the iPad game: you need your own copy of *FTL* for iPad, version 1.6.21, decrypted (copies straight from the App Store are encrypted and don't work), as an `.ipa`, a zip of `FTL.app` or the extracted folder.\nOpen the app and choose it, or open the `.ipa` from your downloads with FTL.\nNever use copies, keys, or files from others.\n",
        "fc2923f6d3e4e578062451e0da6acf0b5f2a49ef" to
            "You need your own copy of **Dante's Inferno for Xbox 360**: the `.iso` image or the already extracted folder (the one with `default.xex` and the `bigfile*.viv` files). Copy it to the phone and choose it in the app.\nNever use copies, keys, or files from others.\n",
        "e85e466f9b8396485e6bb8e23ff38b7c7553980c" to
            "This version is the US one: you need a dump of your own US *Mario Kart DS* cartridge (revision 0), as `.nds`. On the first start tap **Find my ROM** and choose it; the app checks it and prepares the game just once.\nNever use copies, keys, or files from others.\n",
        "031ea7424bf3f67adb2cefc35ebb2a2f1c47ded9" to
            "Dump your Mega Man Legends disc (PlayStation, USA, SLUS-00603) as BIN/CUE: the `.cue` and both `.bin` files.\nIn the app press **Select disc files** and choose the three files at once; other regions don't pass the check.\nNever use copies, keys, or files from others.\n",
        "a1bbff1cb4ad868758303b1cc352573288717a3c" to
            "Copy the disc image (`.iso`, `.7z` or `.zip`) to the phone's Downloads folder. Open the port and press **INSTALL & PLAY**: it unpacks and checks the files (7-8 GB free needed).\n",
        "00cdd5e06dfd26e011065d477c9d078d863b9fb1" to
            "This version uses the graphics and sounds of your own *Geometry Dash* (2.2): if you have it installed from Google Play it takes them from there; if not, it lets you choose the APK of your copy and copies its files.\nNever use copies, keys, or files from others.\n",
        "56d50ae9235f2e327303b5b8b9e97fa65993a41e" to
            "Outlast files for Windows (GOG or Steam)",
        "8fed7ce92e5fbf4852ee349ac13c8d8104e2346c" to
            "This version uses the Windows build: you need your own copy of *Outlast* for PC (tested with the GOG one). From the game folder copy `Binaries/Win32`, `OLGame` and `Engine` to a folder called `game`, and to `game/extra` the DLLs listed in the README (PhysX, APEX, ogg/vorbis and the 32-bit `msvcr100.dll`/`msvcp100.dll`). Put `game` in `Outlast/` on the device's storage and press **Check again** in the app.\nNever use copies, keys, or files from others.\n",
        "716330305ec896c07b6380a4f12b6bfbe705650c" to
            "Copy the whole folder of your GOG Resident Evil 2 (the one with `LeonU.exe` and `ClaireU.exe`) to the phone and choose it in the app; the app copies the files and recompiles the game on the phone.\nNever use copies, keys, or files from others.\n",
        "e1c516fae9dfadba43e4973acbe57ca59c946b58" to
            "Data folder prepared on a PC from your PS2 .iso",
        "2c7a75f9a69b4bcd03f244b7978740790e4f9753" to
            "This version doesn't read the disc directly. On a Windows or Linux PC, unpack the release's package, put your `.iso` of *Resident Evil Code: Veronica X* (PS2) in its `iso` folder, install Python 3.12+ and FFmpeg, and run `Extract-ISO.cmd` (Windows) or `./extract-iso.sh` (Linux).\nCopy the `data` folder it creates to the phone with `adb`, as the project's README explains (Android section).\nNever use copies, keys, or files from others.\n",
        "794fb29b82e832d886ee437151a4d3847188c456" to
            "GTA: Vice City files for PC",
        "e26ffe4b818bef80e34b611c0db4de67085d530b" to
            "Copy the game folder of your PC GTA: Vice City to `reVC` on the internal storage and grant access to all files when it asks.\n",
        "7f117dedaf7c7c67ea7c7d116803b2618af9efd1" to
            "Dr. Robotnik's Ring Racers data files (free)",
        "5abf74d368cdc47dc46b325e35aada5604c15c7d" to
            "This version doesn't include the game's data. Download *Dr. Robotnik's Ring Racers* (it's free) from Kart Krew's website and copy its data files to the `RingRacers` folder on the internal storage.\n",
        "bbb9086f86d41821ab1ab7e58bbd4f40851332bf" to
            "You need an image of your own **Silent Hill NTSC USA version 1.1** disc (`SLUS-007.07`) with full 2352-byte sectors: `.bin` + `.cue`, a single `.bin`, a raw `.iso`, or a `.zip` with them. The first time, the app imports the disc (from half a minute to a few minutes) and needs about 2 GB free.\nNever use copies, keys, or files from others.\n",
        "0a62221feedfd4e9e1b85ce9b7cd97ad633ae645" to
            "The Simpsons: Hit & Run files for PC",
        "9fa2373a022974b668cc410f434eed92b7d4f928" to
            "You need the files of your own PC installation of *The Simpsons: Hit & Run*: the `art`, `movies`, `scripts` and `sound` folders and every `.rcf` in the main folder (including the dialogue one: `dialog.rcf` English, `dialogs.rcf` Spanish, `dialogf.rcf` French, `dialogg.rcf` German). Copy them to the device, for example to `Simpsons` on the internal storage or to `Android/data/com.sevarg.simpsons/files`, and choose that place when the port asks.\nNever use copies, keys, or files from others.\n",
        "31b98cd2b38a0c05c72ecd6ca6b98c5d4de5f657" to
            "Copy the four `pak*.pk3` files from your game's `BaseEF` folder (GOG, a patched CD or a PC installation) to the phone. Open the port and choose them when it asks.\n",
    )

    fun of(text: String): String = texts[sha1(text)] ?: text

    private fun sha1(text: String) = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** This port with its files' texts in English, where the catalog only has them in Spanish. */
fun Port.inEnglish(): Port {
    fun fix(list: List<Asset>) = list.map { a ->
        val label = EnglishTexts.of(a.label)
        val help = a.instructionsMd?.let(EnglishTexts::of)
        if (label == a.label && help == a.instructionsMd) a else a.copy(label = label, instructionsMd = help)
    }
    return copy(assets = fix(assets), forks = forks.map { f -> f.copy(assets = fix(f.assets)) })
}
