#pragma once

// The games' Vulkan driver on Android (the owner's wish, 2026-12-09): the app brings Mesa Turnip T30 by Mr. Purple
// (libvulkan_turnip.so, tools/android/build.ps1), and the launcher settings can put another of his builds in its place
// for all games, downloaded from github.com/MrPurple666/purple-turnip, or one from a file (his .adpkg.zip, an emulator's
// driver .zip with meta.json, or a bare .so). It goes into the app's files/drivers, where SSAActivity hands it to the
// game (--vulkan_driver_custom), and every game's vulkan_driver_choice says "custom"; "bundled" again takes it out.

#include <atomic>
#include <cstdint>
#include <filesystem>
#include <string>
#include <vector>

namespace coreoflight {

// The driver built into the app.
inline constexpr const char* kBundledDriverName = "Turnip T30";

// One of Mr. Purple's builds on GitHub.
struct DriverRelease {
  std::string name;     // "Turnip T29" (from the tag), shown in the list
  std::string date;     // "2026-07-09"
  std::string asset;    // "turnip_mrpurple_T29-toasted.adpkg.zip"
  std::string url;      // its browser_download_url
  uint64_t size = 0;    // bytes
  std::string sha256;   // GitHub's digest of it, lower-case hex; empty if GitHub gave none
};

// His releases with a .zip, newest first, at most `limit`; empty without an answer (`answered` false) or without
// releases. Blocks: call it from a background thread (updates.cpp, where the GitHub requests are).
std::vector<DriverRelease> FetchDriverReleases(size_t limit, bool* answered);

// Where an own driver goes (the app's files/drivers); empty where there is none (not Android).
std::filesystem::path DriversDir();

// The own driver's name ("Turnip T29"), or empty: the games use the built-in one.
std::string InstalledDriverName();

// Puts the driver in `file` (a .zip with a .so, meta.json naming it if there are several, or a .so) in place of an
// earlier own one, named `name` (or meta.json's name, or the file's). False with `error` (English, for the log; the
// caller says it to the player) when it isn't a driver; the old one then stays.
bool InstallDriver(const std::filesystem::path& file, const std::string& name, std::string& error);

// Takes the own driver out: the games use the built-in one again.
void RemoveDriver();

// Every set-up game's vulkan_driver_choice: "custom" (the own driver) or "bundled". `tomls` are the games' settings
// files. Returns how many were written.
int SetGamesDriverChoice(const std::vector<std::filesystem::path>& tomls, bool custom);

}  // namespace coreoflight
