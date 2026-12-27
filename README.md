<div align="center">

<img src=".github/images/android/banner.png" alt="Skylanders: Core of Light for Android" width="100%">

</div>

> [!IMPORTANT]
> **This is only the Android version of [Skylanders: Core of Light](https://github.com/tsapZ/SkylandersCoreOfLight) by [tsapZ](https://github.com/tsapZ).**
> The launcher, its look, its features and the recompiled games are tsapZ's project. This repository adds what Android needs.
> What Core of Light is and what it can do: **[read it in the original](https://github.com/tsapZ/SkylandersCoreOfLight#readme)**.
> Playing on Windows or Linux? Get it there.

<div align="center">

<a href="https://github.com/PixDel/SkylandersCoreOfLight-Android/releases"><img src=".github/images/android/download.png" alt="Download the APK" width="300"></a>

</div>

## What the Android version adds

- **Android support for the first four games:** Spyro's Adventure, Giants, Swap Force and Trap Team, in one app.
- **A second fast renderer, *NativeX*** ([below](#the-renderers)).
- **The second screen** of dual-screen handhelds like the AYN Thor: the portal while you play, the chosen game's videos in the launcher.
- **Made for small screens:** touch controls, four sizes for text and buttons, larger game cards on the start screen.
- **Installing on the device:** choose your disc, and the app downloads the game's package and sets it up. It also fetches a graphics driver that draws the games right.
- **A daily backup** of saves and figures, and **Remove game** to free space without losing a Skylander.

**Left out for now:** SuperChargers, Imaginators, the 3DS games and the real USB Portal of Power (the portal menu works).

## The renderers

The *Renderer* row in a game's graphics settings chooses:

| Name | By | What it is |
|---|---|---|
| **Standard** | the original | copies the Xbox 360's graphics chip; tested the most, slower |
| **New Vulkan** | the original, by [mitch030504](https://github.com/mitch030504) | the original's fast renderer; first choice here for all four games |
| **NativeX** | this Android version, from [NativeXRenderer](https://github.com/Panchovix/NativeXRenderer) by Panchovix | a second fast renderer, experimental |

Measured on an AYN Thor (limit 60 FPS), *New Vulkan* and *NativeX* are about equally fast in all four games.
On another device it can be different, so a tip before a game starts suggests trying both. It can be turned off for each game.

## Getting started

You need a device with a **Qualcomm Snapdragon** (Adreno GPU) and Android 10 or newer, about **8 GB per game**, and
**your own Xbox 360 discs** (USA or Europe) as ISOs or unpacked folders. It is tested on the AYN Thor.

1. Install the APK from the [releases](https://github.com/PixDel/SkylandersCoreOfLight-Android/releases) and allow access to all files.
2. Choose the install folder. The microSD card is suggested.
3. Tap a game, choose your disc of it, and press **A** when it is ready.

Too slow? Lower the game's **3D picture size** (**Y** on its card, Graphics), or try the other renderer.

## More

- **[Android in detail](docs/android.md):** saves and backups, graphics drivers, controls, building it, every change compared to the original, all credits.
- **The games' Android packages:** [Spyro's Adventure](https://github.com/PixDel/SSARecomp-Android), [Giants](https://github.com/PixDel/GiantsRecomp-Android), [Swap Force](https://github.com/PixDel/SwapForceRecomp-Android), [Trap Team](https://github.com/PixDel/TrapTeamRecomp-Android). The app downloads them by itself.
- **Problems on Android** belong in [this repository's issues](https://github.com/PixDel/SkylandersCoreOfLight-Android/issues), not in tsapZ's.

## Credits and license

Core of Light and the recompiled games are by **[tsapZ](https://github.com/tsapZ)** and the people named in
[the original's credits](https://github.com/tsapZ/SkylandersCoreOfLight#credits). The start screen's artwork, the icon and this
page's banner are by or made from the work of **[morpheus284](https://github.com/morpheus284)**
([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)). Android also uses **NativeXRenderer** by Panchovix (MIT),
**Mesa Turnip** in the builds by [Mr. Purple](https://github.com/MrPurple666/purple-turnip) (MIT) and **[FFmpeg](https://ffmpeg.org)**'s
Bink decoder (LGPL 2.1). [All credits](docs/android.md#credits).

MIT, as the original: see [LICENSE](LICENSE). The licenses of everything in the APK are in its `assets/licenses`.

Unofficial fan project, not affiliated with or endorsed by Activision, Toys for Bob or Vicarious Visions. Skylanders is a
trademark of Activision. No game data is included.
