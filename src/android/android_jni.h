#pragma once

// Core of Light for Android: what the launcher asks of the app's Java side (android/app, CoreOfLightActivity and
// friends). Only built for Android (cmake/android.cmake).

#include <cstdint>
#include <filesystem>
#include <functional>
#include <string>
#include <vector>

namespace coreoflight::android {

// Once, on SDL's main thread (it knows the app's class loader): looks up the Java classes, and sets HOME,
// XDG_CONFIG_HOME, XDG_DATA_HOME and TMPDIR so that the Linux code's folders are the app's (HOME is the shared
// storage, so Documents/Skylanders is the data folder every game uses).
void Init();

// The app's private folder (files/), where the games' code goes (the shared storage and a microSD card are mounted
// noexec), and its cache folder.
std::filesystem::path FilesDir();
std::filesystem::path CacheDir();
// The device's shared storage (/storage/emulated/0) and the first microSD card's root, or empty without one.
std::filesystem::path SharedStorage();
std::filesystem::path SdCard();
// Whether the app may use all files (MANAGE_EXTERNAL_STORAGE), and opens Android's page to allow it.
bool AllFilesAccess();
// The selected game (its key, "ssa", and rom folder; empty for none): its videos on the second screen, or where
// it has none that can be played, its Skylanders' pictures (`pictures`: a file, its name, the next file, ...).
void BottomVideos(const std::string& key, const std::filesystem::path& rom, const std::vector<std::string>& pictures,
                  bool german);
void AskAllFilesAccess();

// A GET over HTTPS through Java's HttpURLConnection (redirects only to HTTPS), the body handed to `sink` in pieces
// (false from it stops); `total` is the length the server named, or 0. False on any error or a status other than 200.
bool HttpGet(const std::string& url, const std::vector<std::string>& headers,
             const std::function<bool(const char*, size_t)>& sink, uint64_t* total);

// Starts a game in its own process (the app's GameActivity): its key ("ssa"), the folder with its libraries, the
// folder with its disc's files, its user data folder and settings file, and extra arguments.
bool StartGame(const std::string& key, const std::filesystem::path& lib_dir, const std::filesystem::path& rom,
               const std::filesystem::path& user_data, const std::filesystem::path& config,
               const std::vector<std::string>& extra_args, std::string& error);
// Whether a game started from here is still running (its process).
bool GameRunning();
// The second screen's video plays with its sound (a two-finger tap there, BottomScreen.java): the launcher's title
// music pauses meanwhile.
bool VideoSoundOn();

// The app's own version (versionName, e.g. "0.1.0"): its updates are releases of SkylandersCoreOfLight-Android.
std::string AppVersion();
// Hands a downloaded APK of this app to Android's package installer, which asks the player and installs it (the app
// is ended and can be started again). Empty when the installer took it; "allow" when Android first wants the player
// to allow installs from this app (its settings page is opened); else why not.
std::string InstallApk(const std::filesystem::path& apk);

// Opens a URL in the browser.
void OpenUrl(const std::string& url);

}  // namespace coreoflight::android
