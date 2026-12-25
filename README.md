<div align="center">

  <img src="docs/logo.svg" width="150" alt="PortKraken logo: a purple game cartridge with a face and five arms">

  <h1>PortKraken</h1>

  **Recompiled games on Android, with your own files from Steam, GOG and Epic Games.**

  <p>
    <a href="https://github.com/PrayasJ/portkraken/releases"><b>Download</b></a> ·
    <a href="https://prayasj.github.io/portkraken/"><b>Website</b></a> ·
    <a href="#build-it"><b>Build it</b></a>
  </p>

  <img src="docs/screenshots/library.jpg" width="100%" alt="The library in black and purple: platforms at the side, a featured game and covers">

</div>

PortKraken finds native Android ports of console and PC games (recompilations, decompilations and source ports), installs them from their authors' pages, keeps them up to date and helps you give each one the game files it needs. It works by touch and with a gamepad, on handhelds, tablets and phones.

It is a fork of [**Recompa**](https://github.com/kalasyan/recompa) by [kalasyan](https://github.com/kalasyan). The catalog of over 1,100 ports and most of the app are their work. If you like PortKraken, [support Recompa on Ko-fi](https://ko-fi.com/joeyrt).

## What this fork adds

- **Epic Games.** Sign in on Epic's own page, see which of your games have a port, and download their files straight to it, DLC included. Pause, resume, check and repair work the same as for Steam and GOG.
- **Install with your files.** When a port takes a game you own on Steam, GOG or Epic, one button installs the port and downloads the game's files.
- **Continue playing and Games you own.** Two rows in the library: what you opened last, and the games in your accounts that have a port.
- **Save backups.** Choose a port's save folder and where copies go. PortKraken keeps the last five, makes one before each update and can put any of them back. Ports that keep saves inside their own app can't be copied this way, because Android doesn't allow it.
- **Storage.** What every game and its files take up, with buttons to uninstall or delete them.
- **Home screen shortcuts** to any installed port, with its cover.
- **Its own look, Console.** Black and purple, or light gray, or whichever your device uses. Platforms at the side, big keys, and game pages split into tabs that L1 and R1 switch. Recompa's nine styles are still in Settings.
- **One screen for downloads and updates.** Everything on its way, and every port with a new version.
- **A separate app.** It installs beside Recompa and doesn't touch it.
- **No server of its own, and no usage counts.** Your play history and save copies stay on your device. Recompa's anonymous version count is switched off here.

<p align="center">
  <img src="docs/screenshots/game.jpg" width="49%" alt="A game's page with its cover, two ports to choose from and tabs">
  <img src="docs/screenshots/library-light.jpg" width="49%" alt="The library in light gray">
</p>
<p align="center">
  <img src="docs/screenshots/menu.jpg" width="49%" alt="The main menu: Ports, Tools, Drivers and Apps">
  <img src="docs/screenshots/look.jpg" width="49%" alt="Settings: language, style and theme">
</p>

## What comes from Recompa

- Every APK's SHA-256 and signature are checked before it is installed.
- Your files from **Steam**, **GOG**, a **RomM** server or a local folder, checked against the versions the port accepts.
- Updates for all your ports, and a way back to an earlier version when one breaks something.
- Compatibility reports, ratings and port suggestions, shared with Recompa's players.
- A second-screen view for devices such as the AYN Thor, and a frontend mode that makes the app your home screen.
- English, Spanish, French, Portuguese and German.

## Install

You need Android 8.0 or later.

1. Open the [releases page](https://github.com/PrayasJ/portkraken/releases) on your device and download `portkraken.apk`.
2. Open it. Android asks you to allow installs from your browser or file manager.
3. Pick a port and press **Install**. If it needs game files, its **Files you need** tab brings them from your account or your device.

Play Protect may warn about it, as it does with most apps from outside Google Play that install other apps. The code is all here if you want to check it.

## Your accounts

You sign in to GOG and Epic on their own pages, and to Steam with a QR code or your password, which goes to Steam and is not kept. PortKraken keeps only the access each store gives it, encrypted on your device, and uses it to list and download games you already own. Epic has no public way for other apps to do this, so PortKraken connects the way [Legendary](https://github.com/derrod/legendary) and [Heroic](https://github.com/Heroic-Games-Launcher/HeroicGamesLauncher) do. Epic could change or block that at any time.

## Build it

With JDK 17 and the Android SDK:

```bash
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. [RELEASING.md](RELEASING.md) explains signed versions. The code keeps Recompa's package names so that its changes can still be merged and ports can still ask for files through `recompa-sdk`.

## Problems

- **With a port:** use **Report a bug** or **Report how it runs** on its page. Those go to Recompa's shared reports.
- **With PortKraken:** open an [issue here](https://github.com/PrayasJ/portkraken/issues), not in Recompa's repository.

## Legal

PortKraken includes no games, ROMs or game files. You need your own legitimate copy of each game. Ports belong to their authors and are downloaded from their pages.

PortKraken is not affiliated with Recompa's author, Valve, GOG, Epic Games, Nintendo, Sega, Sony, Microsoft or any game's publisher. Trademarks belong to their owners.

Like Recompa, it was built with the help of AI tools (Claude, by Anthropic).

## License

[GPL-3.0](LICENSE), the same as Recompa. Copyright of the original code belongs to Recompa's authors; the changes made in this fork are listed in its [commit history](https://github.com/PrayasJ/portkraken/commits). Third-party licenses are in [`licenses/`](licenses).
