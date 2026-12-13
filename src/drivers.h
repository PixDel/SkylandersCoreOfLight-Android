#pragma once

// The games' Vulkan driver on Android (the owner's wish, 2026-12-09): the app brings none of its own. On an Adreno
// device it downloads Mesa Turnip T30 by Mr. Purple (the tested one) from github.com/MrPurple666/purple-turnip once by
// itself, and the launcher settings put another of his builds in its place for all games, or one from a file (his
// .adpkg.zip, an emulator's driver .zip with meta.json, or a bare .so). It goes into the app's files/drivers, where
// SSAActivity hands it to the game (--vulkan_driver_custom), and every game's vulkan_driver_choice says "custom";
// "None" takes it out ("system": Qualcomm's driver, which draws the games' 3D scenes wrong). A game where it doesn't
// load says so and leaves load_failed.txt beside it (rexglue vulkan_instance.cpp), shown here at the driver.

#include <atomic>
#include <cstdint>
#include <filesystem>
#include <string>
#include <vector>

namespace coreoflight {

// The tested driver, downloaded by itself and marked in the list.
inline constexpr const char* kRecommendedDriverName = "Turnip T30";

// One of Mr. Purple's builds on GitHub.
struct DriverRelease {
  std::string name;     // "Turnip T29" (from the tag), shown in the list
  std::string date;     // "2026-07-09"
  std::string asset;    // "turnip_mrpurple_T29-toasted.adpkg.zip"
  std::string url;      // its browser_download_url
  uint64_t size = 0;    // bytes
  std::string sha256;   // GitHub's digest of it, lower-case hex; empty if GitHub gave none
  // What its maker says it is for, when a release has two builds (T31: "T31v1" for native ports like these games,
  // plain "T31" for emulators): "ports", "emulators" or empty. Its name then ends in " (Recomp)" or " (Emulator)".
  std::string meant_for;
};

// His releases with a .zip, newest first, at most `limit`; empty without an answer (`answered` false) or without
// releases. Blocks: call it from a background thread (updates.cpp, where the GitHub requests are).
std::vector<DriverRelease> FetchDriverReleases(size_t limit, bool* answered);

// Where an own driver goes (the app's files/drivers); empty where there is none (not Android).
std::filesystem::path DriversDir();

// The installed driver's name ("Turnip T30"), or empty: the games use the system's.
std::string InstalledDriverName();

// Why the installed driver didn't load in a game, as the game wrote it, or empty: it did, or no game has tried yet.
std::string DriverLoadFailure();

// Whether this device's GPU is a Qualcomm Adreno (Turnip runs only there) on Android 11 or newer.
bool DriverPossibleHere();

// Whether a driver was ever chosen or downloaded by itself: then it isn't downloaded by itself (again).
bool DriverChoiceMade();
void MarkDriverChoiceMade();

// Puts the driver in `file` (a .zip with a .so, meta.json naming it if there are several, or a .so) in place of an
// earlier own one, named `name` (or meta.json's name, or the file's). False with `error` (English, for the log; the
// caller says it to the player) when it isn't a driver; the old one then stays.
bool InstallDriver(const std::filesystem::path& file, const std::string& name, std::string& error);

// Takes the driver out: the games use the system's.
void RemoveDriver();

// Every set-up game's vulkan_driver_choice: "custom" (the installed driver) or "system". `tomls` are the games'
// settings files. Returns how many were written.
int SetGamesDriverChoice(const std::vector<std::filesystem::path>& tomls, bool custom);

// Frame generation (Lossless Scaling's, in the games' renderer) needs the player's own Lossless.dll: where the games
// look for it (the app's external files folder, Android/data/<package>/files/Lossless.dll); empty where there is none
// (not Android).
std::filesystem::path LosslessDllPath();
// Copies the player's Lossless.dll there. False with `error` (English) when `file` isn't a Windows DLL.
bool InstallLosslessDll(const std::filesystem::path& file, std::string& error);

}  // namespace coreoflight
