# Core of Light for Android in detail

The short version is in the [README](../README.md). What the Android version shares with the original is described in
[tsapZ's README](https://github.com/tsapZ/SkylandersCoreOfLight#readme).

## Games: reinstall, remove, update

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

## For developers

The Android build: `tools/android/build.ps1` (Android NDK, Android SDK, JDK 17; `-Package` writes the APK into
`dist/`, `-Release` signs it with the key named by `COREOFLIGHT_SIGNING`). The Windows build is tsapZ's
(`cmake --preset release`), and its tests run with `ctest --test-dir out/build/release`.

### Every change compared to tsapZ's Core of Light

| Area | tsapZ's Core of Light | This port (Android) |
|---|---|---|
| Platform | Windows and Linux (SDL3, OpenGL) | **Android arm64** as well (SDL3, OpenGL ES 3, one APK: `android/`, `cmake/android.cmake`, `src/android/`) |
| Games | all six | Spyro's Adventure, Giants, Swap Force and Trap Team (the four with an Android port); SuperChargers and Imaginators are left out on Android |
| 3DS games | its own place on the start screen | left out: their packages are Windows programs |
| Renderers | Standard (DirectX 12, Vulkan) and New Vulkan | Standard (Vulkan), tsapZ's **New Vulkan** as it is, and **NativeX** ([NativeXRenderer](https://github.com/Panchovix/NativeXRenderer) by Panchovix, fitted to these games; in this port since before New Vulkan). One row *Renderer* in a game's settings chooses. |
| Start screen | logo 152 units high, cards 1.9 times as high as wide | the same look with larger game cards (130 units, 1.65 times), smaller round places; a card's text is never smaller than 14 units ([proposed to tsapZ](https://github.com/tsapZ/SkylandersCoreOfLight/issues/333)) |
| Size of text and buttons | "Handheld mode": on or off (10 %) | a setting with four sizes, Normal is 12 % larger |
| Where games come from | setups / tarballs from tsapZ's repositories | ZIP packages of the Android ports (`<Repo>-<version>-android-arm64.zip`) from PixDel's `<Repo>-Android` releases, or put by hand into `Download/CoreOfLight` or `Download` (the newest one wins; `tools/android/game_package.py` makes them) |
| Running a game | a process of its own | the app's `:game` process (`de.pixdel.ssarecomp.SSAActivity` with its second-screen portal, touch overlay and restart activity, one Java side for all four games), its libraries loaded from the app's storage; one game at a time, and opening the launcher while a game runs brings the game back |
| First start | language, data folder, discs | language and **one install folder** for everything (the microSD card's `CoreOfLight` first, the device's, or any): the games' discs go into `<folder>/Games`, saves, figures and settings into `<folder>/Skylanders`; data an earlier installation left there is taken as it is. No skipping. Then the four games, greyed out until installed: tapping one asks for its disc, then downloads, installs and sets it up in one go |
| Games folder | chosen in the launcher | the install folder's `Games` (it can still be changed in the settings); the disc (rom) goes there, the code into the app's own storage (Android loads it from nowhere else). A disc set up before stays found after another folder is chosen (`files/disc_copies.ini`) |
| Folder browser, disc search | drives, Home, Downloads | also the microSD card and the device's storage; "Find my discs" searches both |
| Removing a game | (not in the launcher) | **"Remove game"** in a game's settings, to make room for the next one: its code and Core of Light's own disc copy go, **every Skylander, the settings and play time stay**, and a question decides whether its **saves** stay too (yes unless the player says no), so the next game (or the same one installed again) goes on with the same figures. A disc folder of the player's own is never deleted; refused while a game runs |
| A game's first settings | the game's own defaults | the best picture: the game's original scene size, 30 FPS and New Vulkan as the renderer (written when a game is installed for the first time); turned down in the settings by the player |
| Before a game starts | (nothing) | a tip which renderer to try: the recommendation, the one set now and the speeds measured on the AYN Thor. On the Thor itself it also names a picture size and frame rate for the best looks and for more FPS. A starts, Y opens the game's settings, B goes back; "Don't show this again" is kept for each game (`renderer_hint_off_<game>` in coreoflight.toml; the numbers are in `RendererHintFor`, `src/launcher_ui.cpp`) |
| Daily backup | (none) | once a day, at the start and before a game starts, a copy of the whole data folder (saves, figures, profiles, achievements, play time, the hub's settings; not the disc pictures, logs or caches) in `Backups/Daily/<date>`, the last 30 days. Shared with the PC code |
| Updates | GitHub releases of tsapZ's repositories, the launcher updates itself | the same mechanism, pointed at PixDel's Android repositories (`src/updates.cpp`): the games' packages, and the app itself (`CoreOfLight-<version>-android-arm64.apk`, installed through Android's package installer after the player's yes; it must be signed with the same key). No update is installed under a running game |
| Game settings | asked from the game (`--settings_schema`) | the same, the game's Android build run once in the `:game` process (the current values read from the settings file each time); the package's `settings_schema.json` (from the PC build) is the fallback. The game's own menu keeps its graphics page and "Restart the game" (no `--started_by_launcher`), both edit the file the card shows; the games' menus start at "Very large" |
| Input, logging | mouse, keyboard, pads; a log file | taps and touch as well (hold a card for its settings, drag the settings rows to scroll, controller hints stay after a tap); the log also goes to logcat (tag `CoreOfLight`) |
| Second screen (Ayn Thor's lower one) | (none) | while a game runs: the portal, in the look of the portal menu (tap a figure to put it on; hold one under Recent, then tap "Remove", to take it out of that list). In the launcher: the selected game's soul gem videos, muted, one after another; tap the right half for the next, the left half for the one before, two fingers for the video's sound, shown by a speaker at the top right (the title music pauses meanwhile) (Bink 1 and 2 with FFmpeg's decoder in libbinkvideo.so, LGPL; Giants' early Bink 2 isn't supported, so it shows its Skylanders' pictures instead) |
| App icon | morpheus284's icon (Windows) | the same icon (CC BY 4.0) as the Android launcher icon |
| Network | libcurl | Java's HttpURLConnection, HTTPS only (`android/.../Http.java`) |
| Hashes, archives, USB portal | OpenSSL, libarchive, libusb | zarchive's SHA-256, a small MD5, ZIPs only; no USB portal yet |

The changes to tsapZ's sources are kept inside `#ifdef __ANDROID__` blocks where they can be. Shared with Windows
and Linux, without changing how those behave: the game list as `kAllGames` (Android takes the first four), the
package name suffix, `RemoveGame`, `DeleteSaves`, `DailyBackup`, `SettingsScreen::Close`, the Android parts of
`CMakeLists.txt` and the `thirdparty/SDL` submodule (SDL 3.4.20).

## Credits

- **[tsapZ](https://github.com/tsapZ)**: [Skylanders: Core of Light](https://github.com/tsapZ/SkylandersCoreOfLight),
  the launcher this is an Android add-on to, and the recompilations of the four games.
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
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) (`assets/ui/morpheus284`); the README's banner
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
