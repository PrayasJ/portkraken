<div align="center">

<img src="docs/portkraken.svg" width="128" alt="PortKraken">

# PortKraken

**A game library for Android that installs native ports and runs the PC games you own.**

[![Release](https://img.shields.io/github/v/release/PrayasJ/portkraken?label=release&color=7a56e4)](https://github.com/PrayasJ/portkraken/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-7a56e4)](#requirements)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-7a56e4)](LICENSE)
[![Ko-fi](https://img.shields.io/badge/Ko--fi-support-7a56e4)](https://ko-fi.com/percyx)

[Download](https://github.com/PrayasJ/portkraken/releases/latest) · [Website](https://prayasj.github.io/portkraken/) · [Report a problem](https://github.com/PrayasJ/portkraken/issues)

<img src="docs/screenshots/library.jpg" alt="The PortKraken library on its Ports tab, with store tabs over rows of covers">

</div>

## Overview

Many console and PC games have been rebuilt to run natively on Android, but each port lives on its own page and needs its own game files. PortKraken brings them together. It finds the ports, installs and updates them, and supplies the files they need from the games you already own on Steam, GOG, Epic Games or Amazon Games.

Games without a port can be installed from the same accounts and run on a built-in Windows engine.

PortKraken is based on [Recompa](https://github.com/kalasyan/recompa), and its catalog of ports comes from [recompa.app](https://recompa.app).

PortKraken works with touch and with a controller, on phones, tablets and handhelds. It has no ads and no account of its own, and counts installs only if you agree.

## How it works

1. **Connect.** Sign in to Steam, GOG, Epic Games or Amazon Games, or point PortKraken at your own folder or RomM server. You can also skip this and browse.
2. **Pick.** Choose a port, or a PC game you own. Its page says what it needs, how big it is and whether it is known to run.
3. **Play.** PortKraken downloads the files, checks them and sets the game up.

## Screens

<table>
<tr><td width="50%" valign="top"><img src="docs/screenshots/welcome.jpg" alt="First start: connect a store, or just browse"><br><sub><b>First start: connect a store, or just browse</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/library.jpg" alt="The library: ready to play first"><br><sub><b>The library: ready to play first</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/game.jpg" alt="Your games from every store"><br><sub><b>Your games from every store</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/rows.jpg" alt="The same library as a list"><br><sub><b>The same library as a list</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/port.jpg" alt="A port: install, versions, files and controls"><br><sub><b>A port: install, versions, files and controls</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/pc.jpg" alt="A PC game: play, settings and help"><br><sub><b>A PC game: play, settings and help</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/touch.jpg" alt="The on-screen controller in a game"><br><sub><b>The on-screen controller in a game</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/filters.jpg" alt="Filters and sorting"><br><sub><b>Filters and sorting</b></sub></td></tr>
</table>

<details>
<summary><b>Activity, storage, settings and more</b></summary>

<table>
<tr><td width="50%" valign="top"><img src="docs/screenshots/activity.jpg" alt="Activity: the current download"><br><sub><b>Activity: the current download</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/storage.jpg" alt="Storage: what takes the room"><br><sub><b>Storage: what takes the room</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/settings.jpg" alt="Settings: your accounts and the app"><br><sub><b>Settings: your accounts and the app</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/add.jpg" alt="Add a game of your own"><br><sub><b>Add a game of your own</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/controllers.jpg" alt="Controllers and players"><br><sub><b>Controllers and players</b></sub></td><td width="50%" valign="top"><img src="docs/screenshots/downloads.jpg" alt="When downloads may run"><br><sub><b>When downloads may run</b></sub></td></tr>
<tr><td width="50%" valign="top"><img src="docs/screenshots/backup.jpg" alt="Back up and restore"><br><sub><b>Back up and restore</b></sub></td></tr>
</table>

</details>

### On a phone

<p align="center">
  <img src="docs/screenshots/phone-library.jpg" width="24%" alt="The library on a phone">
  <img src="docs/screenshots/phone-pc.jpg" width="24%" alt="A PC game on a phone">
  <img src="docs/screenshots/phone-storage.jpg" width="24%" alt="Storage on a phone">
  <img src="docs/screenshots/phone-settings.jpg" width="24%" alt="Settings on a phone">
</p>

## Features

### Native ports

- A catalog of more than 1,200 recompilations, decompilations and source ports, searchable by platform and genre.
- One-step setup for many ports: PortKraken installs the port and downloads its files from your store account.
- Updates for every port in one place, and a way back to an earlier version.
- Compatibility reports from other players' devices.
- A filter for games that use two screens, on devices that have them.

### PC games

- Install and play Windows games from your Steam, GOG, Epic Games and Amazon Games libraries, or your own: from a folder, an archive or an installer, no store needed.
- Amazon Games support is new: signing in and listing the library work; installing and starting games has had little testing. It has no cloud saves.
- Games you add yourself are matched by name for their art and details. Search for the right one, or set them by hand.
- Browse an installed game's folder, add files or folders to it, and edit its text and settings files.
- Games start at the screen's full resolution, and at a smaller one if they run slowly there.
- Games shared with you through Steam Family Sharing are shown apart from your own.
- An on-screen controller appears when no physical one is connected. Its buttons can be moved, resized and hidden for each game, and it comes in six themes.
- Several controllers for local multiplayer. Set who is which player, test the buttons, and swap A with B.
- Known fixes for more than 100 games are applied automatically.
- A game's own `ddraw.dll`, or one you add as a mod, is used in place of Windows' own.
- For older games that close with a memory error, a memory crash fix can be switched on in the game's settings.
- PortKraken reads what an installed game needs and gets missing DirectX, Visual C++, .NET and PhysX components at its first start. They come from Microsoft, WineHQ, NVIDIA and the Internet Archive, and are checked before use.
- Before a download, it says if a game is known not to run yet, or uses an anti-cheat that rules out online play.
- Steam games that bring the Rockstar Games Launcher or Ubisoft Connect run it too. You sign in with your own account; in Ubisoft Connect, open the keyboard from the in-game menu. Not every such game has been tried.
- A picture smaller than the screen is enlarged sharply, games can be held to an even speed, and on Snapdragon devices whose driver can, one more picture is made up between every two.
- Games made with Unreal Engine 4 and 5 get lighter graphics by themselves when they ran slowly, and full textures stay.
- Games from your Steam library that only start beside Steam get the part of it they need, fetched from Valve and signed in with your own account. This is new, needs the internet, and may not work for every game.
- Each game has its own settings for picture size, frame limit, start options and the program to start. If a game doesn't start, PortKraken says why where it can, and suggests what to try.
- Controllers that fit the game: use one as a keyboard and mouse, choose what each button does, and aim by moving it.
- PortKraken learns how fast and how hot a game runs, and picks the size and details for its next start by itself.
- A report of the last times a game played: its speed, heat and battery use.
- An FPS display, scaling, touch modes and a keyboard are in the in-game menu.
- Each game has a page with its description, screenshots, trailers, tags and size.
- Filter by store, genre and tag, and sort by name, reviews, release date or size.

### Mods and cheats

- Add a mod as a .zip, a .7z or loose files, choose where it goes, reorder them, and turn any off again: the game's own files come back.
- A finder for the numbers in a game, Cheat Engine tables (values and pointers, not scripts) and trainers, for playing alone. Games with an anti-cheat are left out.
- Games that [Wand](https://wemod.com) has a trainer for show its cheats in the menu while you play. Sign in with your own Wand account, and search Wand's list if a game isn't matched by itself.

### Library and storage

- The library puts what is ready to play first, then your own games, with a tab for each store and a button back to the top.
- Activity shows the current download large, with how far it is, the speed and the time left.
- Downloads can be paused, resumed, verified and repaired, and limited to Wi-Fi, charging or night time. They carry on with the screen off.
- Save folders can be backed up before each update, where Android allows access to them, with copies kept and shared between devices.
- Cloud saves for Steam, Epic and GOG, synced before a game starts and after it ends, and playtime counted on all three.
- Add your PC games to ES-DE or Pegasus.
- See what Epic and GOG give away for free right now, and add it to your library in a tap.
- Copy a game to another device over Wi-Fi instead of downloading it twice, and choose which languages and extras to leave out of a download.
- Collections, favorites, home screen shortcuts and a widget.
- A storage page shows what is free and what takes the rest. Move PC games to an SD card, and delete what you don't need.
- Settings that worked on a device like yours, shared by other players.

## Settings that worked for others

PC games that ran for at least three players with the same graphics chip. Players choose to send these reports.

<p align="center"><img src="https://portkraken-stats.portkraken.workers.dev/shared.svg" width="720" alt="Games, the settings they ran with and their frame rate"></p>

## For frontend developers

A frontend (a launcher, or a home screen for a handheld) can list the PC games installed in PortKraken, show them with their art, and start them. There is no SDK to add: it is one Android content provider and one intent.

Using ES-DE or Pegasus? Nothing to write: **Add to frontend** on a game's page does it.

1. Declare the permission and the package in your manifest:

   ```xml
   <uses-permission android:name="io.github.prayasj.portkraken.permission.READ_LIBRARY" />
   <queries>
       <package android:name="io.github.prayasj.portkraken" />
   </queries>
   ```

   Then ask for it at run time. Android asks the player:

   ```kotlin
   private val askLibrary = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
       if (granted) loadGames()
   }

   askLibrary.launch("io.github.prayasj.portkraken.permission.READ_LIBRARY")
   ```

2. Query the list. Each row is one installed game:

   ```kotlin
   val games = Uri.parse("content://io.github.prayasj.portkraken.library/games")
   contentResolver.query(games, null, null, null, null)?.use { c ->
       while (c.moveToNext()) {
           val title = c.getString(c.getColumnIndexOrThrow("title"))
           val cover = c.getString(c.getColumnIndexOrThrow("cover")) // may be null
           val link = c.getString(c.getColumnIndexOrThrow("link"))
           val component = c.getString(c.getColumnIndexOrThrow("component"))
       }
   }
   ```

3. Start a game with the `link` and `component` of its row:

   ```kotlin
   startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setComponent(ComponentName.unflattenFromString(component)))
   ```

[All columns, including descriptions, genres and screenshots](docs/FRONTENDS.md). Native ports are ordinary Android apps and are not in this list. To open a port's page in PortKraken, view `portkraken://port/<id>`.

## Requirements

| | Minimum |
|---|---|
| Native ports | Android 8.0. Individual ports may need more. |
| PC games | Android 12 and a Snapdragon with an Adreno 7xx or 8xx GPU. Other 64-bit devices are let in untested: Adreno 6xx like these, and Adreno 5xx, Mali, PowerVR and Xclipse on the phone's own driver, where only some games run |
| PC game engine | A separate download of about 82 MB, made once |

PC game support is new, and not every game runs. Demanding games need a powerful device, and online games with an anti-cheat usually don't work.

## Installation

1. Download `portkraken.apk` from the [latest release](https://github.com/PrayasJ/portkraken/releases/latest).
2. Open it, and allow installs from your browser or file manager if Android asks.
3. Open PortKraken and connect your stores under **Accounts**.

To check PortKraken first, see the [VirusTotal report for a test build of 1.9.0](https://www.virustotal.com/gui/file/9c0faa8b81b647e41fb576aefac3c2b253b9f69893bf9cafca9af5f68f1ac981) (0 of 67 flagged). That build is signed with a test key, so its SHA-256 differs from the file you download.

PortKraken tells you when a new version is available. Google Play Protect may show a warning, as it often does for apps that install other apps.

## Privacy and security

- **Sign-in:** GOG and Epic Games open their own sign-in pages. Steam uses a QR code, or your password with approval in the Steam app; the password is sent only to Steam and never stored.
- **Access:** the tokens the stores issue are encrypted and stay on your device.
- **Installs:** the SHA-256 checksum and signature of each port are checked before it is installed.
- **Counting:** if you agree when asked, the app sends a random number, its version, your device's model, graphics chip and Android version; the server adds the country and keeps no IP address. You can turn it off in Settings.
- **Reports:** ratings, how a game ran, "didn't work" and problem reports are sent only when you press the button for them; they go to PortKraken's server, not the catalog's. A log goes only if you add it, shown first, with names and addresses taken out as far as they can be found. To count how many agree, a how-it-ran or "didn't work" report is kept with a scrambled code made from your network address, different for each game; the address itself isn't kept.
- **From our server:** what others with your graphics chip found, suggested settings, notices and signed game fixes. See [`stats/`](stats).
- **Windows helpers:** the few small programs that run Steam beside a game and drive cheats are not in the app, because some virus scanners flag them. They are built from [`tools/`](tools), downloaded from this repository's releases when first needed, and only the exact expected files are used.

Epic Games has no official way for third-party apps to access a library. PortKraken uses the same method as [Legendary](https://github.com/derrod/legendary) and [Heroic](https://github.com/Heroic-Games-Launcher/HeroicGamesLauncher), which Epic could change at any time.

## Building from source

You need JDK 17 and the Android SDK.

```bash
git clone https://github.com/PrayasJ/portkraken.git
cd portkraken
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. To run the tests:

```bash
./gradlew :core:test :app:testDebugUnitTest :wine:testDebugUnitTest
```

| Module | Contents |
|---|---|
| `app` | The Android app |
| `core` | Catalog, store and download logic, without Android dependencies |
| `wine` | The Windows engine |
| `engine` | How the engine's Wine, FEX and graphics drivers are built ([versions and changes](docs/ENGINE.md)) |
| `tools` | The Windows helpers and maintenance scripts |

[RELEASING.md](RELEASING.md) describes how versions are signed and published.

## Support

- For a problem with PortKraken, open an [issue](https://github.com/PrayasJ/portkraken/issues) with your device model and Android version.
- For a problem with a port, use **Report a bug** on its page in the app.
- PortKraken is free. You can support its development on [Ko-fi](https://ko-fi.com/percyx).

## Legal

PortKraken does not include or distribute games, ROMs or game files. You need a legitimate copy of each game. Ports belong to their authors and are downloaded from their own pages.

PortKraken is not affiliated with Valve, GOG, Epic Games, Nintendo, Sega, Sony, Microsoft or any game publisher. All trademarks belong to their owners.

## License

PortKraken is released under the [GNU General Public License v3.0](LICENSE). The lists of game fixes and anti-cheats come from [umu-protonfixes](https://github.com/Open-Wine-Components/umu-protonfixes), [Proton](https://github.com/ValveSoftware/Proton), [GameNative](https://github.com/utkarshdalal/GameNative) and [Are We Anti-Cheat Yet](https://github.com/AreWeAntiCheatYet/AreWeAntiCheatYet). See [NOTICE](NOTICE) for attribution and [`licenses/`](licenses) for third-party licenses.
