<div align="center">

<img src=".github/images/android/banner.png" alt="Skylanders: Core of Light for Android" width="100%">

<p>
Spyro's Adventure, Giants, Swap Force and Trap Team on Android, from your own Xbox 360 discs.<br>
One app: the games are installed from inside it.
</p>

<p>
<a href="https://github.com/PixDel/SkylandersCoreOfLight-Android/releases"><img src=".github/images/android/download.png" alt="Download the APK" width="300"></a>
</p>

<p>
<sub><a href="#screenshots">Screenshots</a> · <a href="#getting-started">Getting started</a> · <a href="#the-four-games">The games</a> · <a href="#your-saves-and-figures">Your saves</a> · <a href="#graphics-driver">Driver</a> · <a href="#controls">Controls</a> · <a href="#help">Help</a> · <a href="https://github.com/PixDel/SkylandersCoreOfLight-Android/issues">Report a problem</a></sub>
</p>

</div>

> [!NOTE]
> **Based on [Skylanders: Core of Light](https://github.com/tsapZ/SkylandersCoreOfLight) by tsapZ.**
> Core of Light is his launcher for the recompiled Skylanders games on **Windows and Linux**: if you play on a PC,
> get it there. This repository is an independent Android port of it by PixDel, with the launcher's code, design
> and most of its features from tsapZ's project (MIT, its license is kept in [LICENSE](LICENSE)).
> Problems of the Android version belong here, not in his repository.

## What it is

Core of Light for Android is a launcher and a console-style dashboard for the Skylanders games that were
recompiled from the Xbox 360 to run natively, without an emulator. You install one APK. Everything else
happens inside it:

- **Pick a folder once** (the microSD card is suggested) and everything goes there: the games, your saves, your figures.
- **Tap a game, pick your disc.** Core of Light downloads the game's program from its repository, sets up your disc
  (an ISO or an unpacked folder) and the game is ready. Afterwards it tells you the ISO isn't needed any more.
- **Every Skylander in one place**, shared by all four games, with the portal menu opening by itself when a game asks for a figure.
- **Saves you can go back to:** copies when a game starts and ends, every hour while it runs, and once a day a copy of everything.
- **Made for handhelds** like the Ayn Thor: a controller, touch, and the Thor's second screen.

Nothing of the games comes with the app or with the game packages. You need your own discs.

> Unofficial fan project. Not affiliated with or endorsed by Activision, Toys for Bob or Vicarious Visions.

## Screenshots

These are Core of Light's own screens, without anything from the games.

<table>
<tr>
<td width="50%"><img src=".github/images/android/welcome.png" alt="First start: the install folder"></td>
<td width="50%"><img src=".github/images/android/discs.png" alt="Choosing the discs"></td>
</tr>
<tr>
<td><sub><b>First start:</b> one folder for everything, the microSD card first.</sub></td>
<td><sub><b>Your discs:</b> choose a game's disc, or let Core of Light search the device; others found next to it can be ticked too.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/images/android/setting-up.png" alt="Setting up"></td>
<td width="50%"><img src=".github/images/android/done.png" alt="Done"></td>
</tr>
<tr>
<td><sub><b>Setting up:</b> the game's package is installed and the disc unpacked, one game after the other.</sub></td>
<td><sub><b>Done:</b> every game ready. An ISO you set a game up from can be deleted then.</sub></td>
</tr>
</table>

## Getting started

1. Download `CoreOfLight-<version>-android-arm64.apk` from the [releases](https://github.com/PixDel/SkylandersCoreOfLight-Android/releases) and install it.
2. Open it and allow **access to all files**: it reads your discs and keeps everything in the folder you choose.
3. Choose the **install folder**. The microSD card's `CoreOfLight` is suggested; games go into `Games`, your saves and figures into `Skylanders`.
4. **Tap a game** on the start screen and choose your disc of it: an Xbox 360 ISO or an unpacked disc folder.
   Copying or unpacking takes a few minutes per game (longer on a slow microSD card).
5. Press **A** (or tap the card) to play.

A game's first settings are the best picture: the game's original size, the better renderer for that game and 30 FPS, as on
the console. If your device can't keep up, lower the **3D picture size** in the game's settings (**Y** on its card).

**On the Ayn Thor all four games played well at these settings**, at 30 FPS, and depending on the game and the
scene even faster with the limit raised.

## What you need

- An Android device with a **Qualcomm Snapdragon** (Adreno GPU) and Android 10 or newer. Tested on the **Ayn Thor**
  (Snapdragon 8 Gen 2); earlier versions on the Honor MagicPad 2.
- About **8 GB per game** in the install folder.
- **Your own discs** of the games (USA or Europe), as ISOs or unpacked folders.
- A controller is best; touch works too.

## The four games

| Game | Android port | Status |
|---|---|---|
| Skylanders: Spyro's Adventure (2011) | [SSARecomp-Android](https://github.com/PixDel/SSARecomp-Android) | playable, beta |
| Skylanders: Giants (2012) | [GiantsRecomp-Android](https://github.com/PixDel/GiantsRecomp-Android) | playable, beta |
| Skylanders: Swap Force (2013) | [SwapForceRecomp-Android](https://github.com/PixDel/SwapForceRecomp-Android) | playable, beta |
| Skylanders: Trap Team (2014) | [TrapTeamRecomp-Android](https://github.com/PixDel/TrapTeamRecomp-Android) | playable, beta |

Each is an Android port of tsapZ's recompilation of the game. Their repositories have no APK of their own:
their releases hold the game package that Core of Light downloads. SuperChargers and Imaginators, which the PC
version also has, aren't on Android.

**Reinstalling a game:** in its settings (Graphics, second to last row) **Reinstall game** looks on GitHub for its
newest package and puts its code in again, as an update does; saves, figures, the disc and the settings stay.

**Removing a game:** in its settings (Graphics, last row) **Remove game** frees its space. Your Skylanders always
stay; you are asked whether its saves stay too (yes, unless you say otherwise). Install it again any time.

**Updates:** Core of Light looks for new versions of itself and of the games and installs the games' updates by
itself (never under a running game). An update of the app itself asks first.

## Your saves and figures

Everything that's yours is in the install folder's `Skylanders`: `Figures` for every Skylander (all four games use
them), and a folder per game with its saves and achievements.

Backups are made by themselves:

- each **save**, when a game starts and ends and every hour while it runs (the newest 10 of each stay; **RT** on a card shows them and puts one back),
- each **figure**, before a game first writes to it and every 30 minutes (the newest 10 of each),
- and **once a day the whole folder** (saves, figures, profiles, achievements, play time) into `Backups/Daily`, the last 30 days.

## Graphics driver

Qualcomm's own Vulkan driver draws the games' 3D scenes wrong, so they draw with **Mesa Turnip** by Mr. Purple.
The app doesn't bring one along: on a Snapdragon device it downloads **T30**, the tested one, from
[his GitHub](https://github.com/MrPurple666/purple-turnip/releases) by itself on its first start. **Launcher
settings → Graphics driver** puts another one in for all four games, from their next start:

- **one of Mr. Purple's builds**, listed and downloaded from GitHub (T30 is marked *recommended, tested*),
- **a driver from a file**: a Turnip `.zip` as emulators take it (with `meta.json`) or a bare `.so`, or
- **none**: the games use Qualcomm's driver.

Before a driver is used, Core of Light checks that your Android has every function it calls: Mr. Purple's T29,
for example, needs Android 16 and is turned down on an Android 13 device. If a driver still doesn't load, the
game says so when it starts (it then runs on Qualcomm's driver and draws wrong), and the driver row says
**doesn't load!** until you choose another one. A game package from before it said so itself is watched by Core of
Light: if the driver isn't loaded 45 seconds into the game, the same message comes up.

## Controls

| | Controller | Keyboard | Touch |
|---|---|---|---|
| Play the chosen game | A | Enter | tap the card |
| The game's settings | Y | Tab | hold the card |
| Set up a disc | X | D | |
| Saves and backups | RT | S | |
| Achievements | RB | E | |
| Figure library | Start | F | |
| Profiles | Back | P | |
| The launcher's settings | LB | Q | |

On the **Ayn Thor's second screen** the chosen game's soul gem videos play; tap its right half for the next one,
the left half for the one before, two fingers for sound.

## Help

- **The game is slow:** lower its 3D picture size (Y on its card, Graphics), or compare the other choices of *Renderer* there.
- **A disc isn't recognised:** it must be an Xbox 360 disc of the game (USA or Europe); a folder must contain its `default.xex`.
- **No room:** remove a game you aren't playing (its settings, last row); your figures stay.
- **Not there yet:** the real USB Portal of Power (the virtual portal menu works), GPUs other than Adreno, and some
  launcher settings that only make sense on a PC are still shown.

Report problems in the [issues](https://github.com/PixDel/SkylandersCoreOfLight-Android/issues), with your device and what happened.

## For developers

The Android build: `tools/android/build.ps1` (Android NDK, Android SDK, JDK 17; `-Package` writes the APK into
`dist/`, `-Release` signs it with the key named by `COREOFLIGHT_SIGNING`). The Windows build is tsapZ's
(`cmake --preset release`), and its tests run with `ctest --test-dir out/build/release`.

<details>
<summary><b>What this port changes compared to tsapZ's Core of Light</b></summary>

| Area | tsapZ's Core of Light | This port (Android) |
|---|---|---|
| Platform | Windows and Linux (SDL3, OpenGL) | **Android arm64** as well (SDL3, OpenGL ES 3, one APK: `android/`, `cmake/android.cmake`, `src/android/`) |
| Games | all six | Spyro's Adventure, Giants, Swap Force and Trap Team (the four with an Android port); SuperChargers and Imaginators are left out on Android |
| 3DS games | its own place on the start screen | left out: their packages are Windows programs |
| Renderers | Standard (DirectX 12, Vulkan) and New Vulkan | Standard (Vulkan), tsapZ's **New Vulkan** as it is, and **NativeX** ([NativeXRenderer](https://github.com/Panchovix/NativeXRenderer) by Panchovix, fitted to these games; in this port since before New Vulkan). One row *Renderer* in a game's settings chooses. Known problem: Trap Team can stop drawing for good with New Vulkan (seen on the AYN Thor, cause not found yet), so it starts with NativeX |
| Start screen | logo 152 units high, cards 1.9 times as high as wide | the same look with larger game cards (130 units, 1.65 times), smaller round places; a card's text is never smaller than 14 units ([proposed to tsapZ](https://github.com/tsapZ/SkylandersCoreOfLight/issues/333)) |
| Size of text and buttons | "Handheld mode": on or off (10 %) | a setting with four sizes, Normal is 12 % larger |
| Where games come from | setups / tarballs from tsapZ's repositories | ZIP packages of the Android ports (`<Repo>-<version>-android-arm64.zip`) from PixDel's `<Repo>-Android` releases, or put by hand into `Download/CoreOfLight` or `Download` (the newest one wins; `tools/android/game_package.py` makes them) |
| Running a game | a process of its own | the app's `:game` process (`de.pixdel.ssarecomp.SSAActivity` with its second-screen portal, touch overlay and restart activity, one Java side for all four games), its libraries loaded from the app's storage; one game at a time, and opening the launcher while a game runs brings the game back |
| First start | language, data folder, discs | language and **one install folder** for everything (the microSD card's `CoreOfLight` first, the device's, or any): the games' discs go into `<folder>/Games`, saves, figures and settings into `<folder>/Skylanders`; data an earlier installation left there is taken as it is. No skipping. Then the four games, greyed out until installed: tapping one asks for its disc, then downloads, installs and sets it up in one go |
| Games folder | chosen in the launcher | the install folder's `Games` (it can still be changed in the settings); the disc (rom) goes there, the code into the app's own storage (Android loads it from nowhere else). A disc set up before stays found after another folder is chosen (`files/disc_copies.ini`) |
| Folder browser, disc search | drives, Home, Downloads | also the microSD card and the device's storage; "Find my discs" searches both |
| Removing a game | (not in the launcher) | **"Remove game"** in a game's settings, to make room for the next one: its code and Core of Light's own disc copy go, **every Skylander, the settings and play time stay**, and a question decides whether its **saves** stay too (yes unless the player says no), so the next game (or the same one installed again) goes on with the same figures. A disc folder of the player's own is never deleted; refused while a game runs |
| A game's first settings | the game's own defaults | the best picture: the game's original scene size, 30 FPS and the renderer that ran best on the AYN Thor (New Vulkan for Giants and Swap Force, NativeX for Spyro's Adventure and Trap Team) (written when a game is installed for the first time); turned down in the settings by the player |
| Daily backup | (none) | once a day, at the start and before a game starts, a copy of the whole data folder (saves, figures, profiles, achievements, play time, the hub's settings; not the disc pictures, logs or caches) in `Backups/Daily/<date>`, the last 30 days. Shared with the PC code |
| Updates | GitHub releases of tsapZ's repositories, the launcher updates itself | the same mechanism, pointed at PixDel's Android repositories (`src/updates.cpp`): the games' packages, and the app itself (`CoreOfLight-<version>-android-arm64.apk`, installed through Android's package installer after the player's yes; it must be signed with the same key). No update is installed under a running game |
| Game settings | asked from the game (`--settings_schema`) | the same, the game's Android build run once in the `:game` process (the current values read from the settings file each time); the package's `settings_schema.json` (from the PC build) is the fallback. The game's own menu keeps its graphics page and "Restart the game" (no `--started_by_launcher`), both edit the file the card shows; the games' menus start at "Very large" |
| Input, logging | mouse, keyboard, pads; a log file | taps and touch as well (hold a card for its settings, drag the settings rows to scroll, controller hints stay after a tap); the log also goes to logcat (tag `CoreOfLight`) |
| Second screen (Ayn Thor's lower one) | (none) | while a game runs: the portal, in the look of the portal menu (tap a figure to put it on or take it off). In the launcher: the selected game's soul gem videos, muted, one after another; tap the right half for the next, the left half for the one before, two fingers for the video's sound, shown by a speaker at the top right (the title music pauses meanwhile) (Bink 1 and 2 with FFmpeg's decoder in libbinkvideo.so, LGPL; Giants' early Bink 2 isn't supported, so it shows its Skylanders' pictures instead) |
| App icon | morpheus284's icon (Windows) | the same icon (CC BY 4.0) as the Android launcher icon |
| Network | libcurl | Java's HttpURLConnection, HTTPS only (`android/.../Http.java`) |
| Hashes, archives, USB portal | OpenSSL, libarchive, libusb | zarchive's SHA-256, a small MD5, ZIPs only; no USB portal yet |

The changes to tsapZ's sources are kept inside `#ifdef __ANDROID__` blocks where they can be. Shared with Windows
and Linux, without changing how those behave: the game list as `kAllGames` (Android takes the first four), the
package name suffix, `RemoveGame`, `DeleteSaves`, `DailyBackup`, `SettingsScreen::Close`, the Android parts of
`CMakeLists.txt` and the `thirdparty/SDL` submodule (SDL 3.4.20).

</details>

## Credits

- **[tsapZ](https://github.com/tsapZ)**: [Skylanders: Core of Light](https://github.com/tsapZ/SkylandersCoreOfLight),
  the launcher this is a port of, and the recompilations of the four games.
- **Mesa's Turnip** Vulkan driver for Adreno GPUs (MIT): **Mr. Purple**'s builds
  ([purple-turnip](https://github.com/MrPurple666/purple-turnip)), downloaded by the app (T30 is the tested one); **[FFmpeg](https://ffmpeg.org)**'s
  Bink decoder for the second screen's videos (LGPL 2.1, `libbinkvideo.so`); **[SDL](https://libsdl.org)** (zlib).
- **[skylanders-portal](https://github.com/TheBiemGamer/skylanders-portal)** by TheBiemGamer: the
  portal library the launcher shares with the games (figure catalog and figure files), here in a
  fork with the shared menus on top. Submodule; keeps its own license.
- **[morpheus284](https://github.com/morpheus284)**: the start screen's look (the sky, the framed
  cards with their badges, the title plate and the bar at the bottom) follows his concept
  ([#78](https://github.com/tsapZ/SkylandersCoreOfLight/issues/78)); the card frames, the bottom
  bar, the start screen's background and the launcher's icon are his artwork, under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) (`assets/ui/morpheus284`); the banner at the top
  is made from them.
- **[Dear ImGui](https://github.com/ocornut/imgui)** by Omar Cornut draws the launcher. Submodule
  (MIT).
- **[stb_image](https://github.com/nothings/stb)** by Sean Barrett: its zlib decoder unpacks
  Imaginators' archives for the language import, in `thirdparty/stb` (public domain / MIT).
- **[ZArchive](https://github.com/Exzap/ZArchive)** by Exzap reads Cemu's .wua files for the Wii U
  figures (MIT-0), on **[zstd](https://github.com/facebook/zstd)** by Meta (BSD). Submodules.
- **[Noto Sans](https://github.com/notofonts/latin-greek-cyrillic)** by the Noto Project Authors, the
  font where Windows' Segoe UI isn't there (Wine / Proton) and on the pictures at the top, in
  `fonts/` (SIL Open Font License, `fonts/OFL.txt`).
- **[SkyP4tcher](https://github.com/SkyP4tcher)**: superpatcher and imagipatcher, the converters behind
  the Wii U figures, downloaded as a package ([CoreOfLight-WiiU-Tools](https://github.com/tsapZ/CoreOfLight-WiiU-Tools),
  LGPL-2.1-or-later).
- **[mitch030504](https://github.com/mitch030504)**: the Linux port of the launcher and the games, and the
  search for unpacked discs.
- Figure save-data decoding builds on public reverse-engineering of the Skylanders NFC format,
  among others **[SkyReader](https://github.com/reedstrm/SkyReader)**.
- Reading the Xbox discs follows the XDVDFS format as [extract-xiso](https://github.com/XboxDev/extract-xiso)
  and [Xenia](https://xenia.jp) read it.

## License

MIT, see [LICENSE](LICENSE), as in tsapZ's project. The licenses of everything the APK ships
are in its `assets/licenses`. Skylanders is a trademark of Activision; this project is not affiliated with or
endorsed by Activision, and it ships no game data.
