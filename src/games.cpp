#include "games.h"

#ifdef _WIN32
#include <windows.h>
#include <cwctype>
#else
#include <SDL3/SDL.h>
#endif

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <iterator>
#include <fstream>
#include <optional>
#include <thread>
#include <unordered_map>

#include "portal/data_folder.h"
#include "portal/figure_catalog.h"
#include "portal/figure_file.h"
#include "portal/one_copy.h"
#ifndef _WIN32
#include "game_install.h"
#endif
#include "gpu_tier.h"
#include "handheld.h"
#include "hub_log.h"  // WineVersion
#include "platform.h"
#include "setup_language.h"
#include "profiles.h"
#ifdef __ANDROID__
#include "android/android_jni.h"
#include "zip_extract.h"
#include "drivers.h"
#include "game_settings.h"  // WriteGameSetting
#include "hub_settings.h"   // the launcher's language
#endif
#include "updates.h"  // Offline

namespace coreoflight {
namespace {

namespace fs = std::filesystem;

constexpr char kConfigFile[] = "coreoflight.ini";
// "figures = <folder>" in coreoflight.ini, as a game's portal_figures_dir: empty for the shared one.
fs::path g_figures_dir;
#ifdef _WIN32
#define COL_EXE_EXT ".exe"
constexpr char kBuildDir[] = "out/build/win-amd64-release";
constexpr char kRuntimeLibrary[] = "rexruntime.dll";
#else
#define COL_EXE_EXT ""
constexpr char kBuildDir[] = "out/build/linux-" COREOFLIGHT_LINUX_ARCH "-release";
constexpr char kRuntimeLibrary[] = "librexruntime.so";
#endif

// Each repository pins its disc's default.xex in docs/game/default.xex.sha256 and its code in
// docs/game/default.xex.code: another pressing with the same code (another language set) runs too.
const std::vector<Game> kAllGames = {
    {"ssa", "Spyro's Adventure", "Spyro's Adventure", 2011, 0x415608AB, "ssarecompiled" COL_EXE_EXT, "SSARecomp",
     "Spyro's Adventure Recompiled",
     "e195f5130c1e23fb4654baf7c383ef97d02c89aeb7d4389705ae31235646ef7b,"
     "82110000:0a6b070c95f730a77a8662afdbbb297a15ce8a465c344951ab5ff1bb94bd802d", 16, 0,
     "{2B356600-5297-425A-A646-8498A7AAC307}",
     // Its text and menus are in a folder per language; an extract tool that left those out gave a
     // game that froze on its title screen (CoL #64).
     "text/*/global.lxb,ui/*/hudmenu.str"},
    {"giants", "Giants", "Giants", 2012, 0x415608DA, "giantsrecompiled" COL_EXE_EXT, "GiantsRecomp",
     "Giants Recompiled",
     "12d1e29e4f07fbc559bc1a4988dd6bf346c3d16e30cbf862e2683e862f9fc09e,"
     "82150000:9fb7c356cbba689b46370ce2c1d5228e8e41b47d019ddfbdf49fd8a96c6584fe", 112, 4614,
     "{1F12B332-CD84-471A-BE9F-7F3BFA614A6D}"},
    {"swapforce", "Swap Force", "Swap Force", 2013, 0x415608E9, "swapforcerecompiled" COL_EXE_EXT, "SwapForceRecomp",
     "Swap Force Recompiled",
     "dc58d3851bbd89935e9ecf2ee84b158ec400f049da46c937a4713477a50c79d7,"
     "823E0000:0dcab6aa8cfb5c82f42e603d165a1966615073bf1f4372bd1733cd5fcca3e31b", 2015, 8192,
     "{C3E00C3F-6CE0-4100-BD9B-13F9B4A8CCBA}"},
    {"trapteam", "Trap Team", "Trap Team", 2014, 0x41560911, "trapteamrecompiled" COL_EXE_EXT, "TrapTeamRecomp",
     "Trap Team Recompiled",
     "f1d2373e4507e21cc371e6f22d02e909602a1b5bc4704896c3c099cc64002a35,"
     "821A0000:08c372fa42acfd04eb2d3ec047dfe92552e67c597d46f4f174673d2ee8c65687", 462, 12288,
     "{9A774956-7256-4E2C-A3D6-418903FC71B6}"},
    {"superchargers", "SuperChargers", "SuperChargers", 2015, 0x4156091F, "superchargersrecompiled" COL_EXE_EXT,
     "SuperChargersRecomp", "SuperChargers Recompiled",
     // The European English / German and Spanish / Italian discs (one build), and the French / Dutch and
     // Scandinavian ones (another build, pin 82450000:d379ae25...): the download carries an exe for each, and the
     // game started with the other build's disc starts that build's exe itself (SuperChargersRecomp discs.md,
     // 2026-11-26; before, the download refused those discs: #135, #118).
     "02ff6672d460c9aaa54e69d584af67a7138c6c93cde5e04b0da4284207be7c61,"
     "02846647633e93c627e74b92d3ad63a90e1504546958fc8d81e28ac65de1f9bc,"
     "c6b1d7a32195ace94f31a49d750b06b01c817ed70ce3a41f3d977d3d80241f10,"
     "71063aafa3f0ce3270d92fdf7e38a543a3056a385430b87ba672409e3e5a5c58,"
     "82450000:3140330d024070a570409f8ebb651593ffdf5e038495721f2ca3538dbecd4671,"
     "82450000:d379ae251fb9336a3ea4aadd46bfb6f0a51d5bef2cbc26b704e3c43c95234f7f", 3412, 16640,
     "{44F04CDA-C049-4558-AAA6-25A6E7932D71}"},
    {"imaginators", "Imaginators", "Imaginators", 2016, 0x41560930, "imaginatorsrecompiled" COL_EXE_EXT,
     "ImaginatorsRecomp", "Imaginators Recompiled",
     "4298c4f6fb1684bed34dd8d2292b508782b37e3709ba1ed58b08ec334a9f7029,"
     "82480000:91c6d66ea09dff54b1650fb9b446081dcb180095e9d29b60a0432ea284e8ea7f", 601, 20480,
     "{3D80E212-E302-4422-9B7B-6AFAF712400E}"},
};
#ifdef __ANDROID__
// Core of Light for Android: SuperChargers and Imaginators have no Android port (yet), so they are left out.
const std::vector<Game> kGames(kAllGames.begin(), kAllGames.begin() + 4);
#else
const std::vector<Game>& kGames = kAllGames;
#endif

std::string Trim(std::string s) {
  const auto first = s.find_first_not_of(" \t\r\n\"");
  const auto last = s.find_last_not_of(" \t\r\n\"");
  return first == std::string::npos ? std::string() : s.substr(first, last - first + 1);
}

fs::path DefaultGamesRoot() {
#ifdef _WIN32
  return LocalAppDataDir() / "Programs";
#elif defined(__ANDROID__)
  // Shared storage, where the player can see and copy a disc (the code itself can't live there: AndroidPackageDir).
  return android::SharedStorage() / "CoreOfLight" / "Games";
#else
  return LocalAppDataDir() / "CoreOfLight" / "Games";
#endif
}

}  // namespace

std::unordered_map<std::string, std::string> ReadIni(const fs::path& path) {
  std::unordered_map<std::string, std::string> out;
  std::ifstream in(path);
  std::string line;
  bool first = true;
  while (std::getline(in, line)) {
    // Notepad saves UTF-8 with a byte order mark in front of the first key.
    if (first && line.starts_with("\xEF\xBB\xBF")) line.erase(0, 3);
    first = false;
    const auto comment = line.find_first_of(";#");
    if (comment != std::string::npos) line.resize(comment);
    const auto eq = line.find('=');
    if (eq == std::string::npos) continue;
    out[Trim(line.substr(0, eq))] = Trim(line.substr(eq + 1));
  }
  return out;
}

bool AnySharesProgress(const std::vector<fs::path>& exes) {
  return std::any_of(exes.begin(), exes.end(), [](const fs::path& exe) {
    if (exe.empty()) return false;
    const auto settings = ReadIni(exe.parent_path() / (UserDataName(exe) + ".toml"));
    const auto it = settings.find("portal_shared_progress");
    return it != settings.end() && (it->second == "true" || it->second == "1");
  });
}

namespace {
fs::path g_documents_dir;  // --documents=<folder>
}  // namespace

fs::path DocumentsDir() { return g_documents_dir.empty() ? skylanders::DocumentsFolder() : g_documents_dir; }

void SetDocumentsDir(const fs::path& dir) { g_documents_dir = dir; }

bool DocumentsMoved() { return !g_documents_dir.empty(); }

std::string UserDataName(const fs::path& exe) {
  std::string stem = exe.stem().string();
  if (stem.ends_with("recompiled")) stem.resize(stem.size() - 4);
  return stem;
}

namespace {
fs::path g_skylanders_override;  // SetSkylandersDirOverride
}  // namespace

fs::path SkylandersDir() {
  if (!g_skylanders_override.empty()) return g_skylanders_override;
  // Portable data (#47): next to Core of Light, on a --documents copy too (portable-data.txt is on
  // purpose).
  if (const fs::path portable = skylanders::PortableFolder(); !portable.empty()) return portable / "Skylanders";
  return g_documents_dir.empty() ? skylanders::DataFolder() : g_documents_dir / "Skylanders";
}

std::string StoredFolder(const fs::path& dir) {
  const fs::path portable = skylanders::PortableFolder();
  const fs::path::string_type inside = portable.native() + fs::path::preferred_separator;
  const fs::path keep = !portable.empty() && dir.native().starts_with(inside) ? dir.lexically_relative(portable) : dir;
  return PathUtf8(keep);
}

fs::path FolderFromStored(const std::string& text) {
  fs::path dir = PathFromUtf8(text);
  if (dir.is_relative()) {
    const fs::path portable = skylanders::PortableFolder();
    if (!portable.empty()) dir = portable / dir;
  }
  return dir;
}

void SetSkylandersDirOverride(const fs::path& dir) { g_skylanders_override = dir; }

fs::path GameFolderName(const fs::path& exe) {
  const std::string_view folder = skylanders::GameFolderForExe(UserDataName(exe));
  return PathFromUtf8(folder.empty() ? UserDataName(exe) : std::string(folder));
}

namespace {

bool IsFile(const fs::path& p) {
  std::error_code ec;
  return fs::is_regular_file(p, ec);
}

// The folder a game runs in and its rom folder. The games look for rom\ in their working folder
// (game_data_root, default "rom"): an installed game has it next to its exe, a developer's build
// in the repository three folders up (<repo>\out\build\win-amd64-release\<exe>).
void FindRom(const fs::path& exe, fs::path& workdir, fs::path& rom) {
  fs::path dir = exe.parent_path();
  for (int up = 0; up < 4 && !dir.empty(); ++up, dir = dir.parent_path()) {
    if (IsFile(dir / "rom" / "default.xex")) {
      workdir = dir;
      rom = dir / "rom";
      return;
    }
    if (dir == dir.parent_path()) break;
  }
  workdir = exe.parent_path();
  rom = workdir / "rom";
}

}  // namespace

bool HasTitleUpdate(const fs::path& exe) {
  if (!exe.has_parent_path()) return false;
  if (!IsFile(exe.parent_path() / ((fs::path(exe.stem()) += "_update") += exe.extension()))) return false;
  fs::path workdir, rom;
  FindRom(exe, workdir, rom);
  return IsFile(workdir / "update" / "default.xexp");
}

namespace {

// Where the game's installer put it: InstallLocation of its uninstall entry (per user, else for
// everyone), wherever that is (a library folder, a folder chosen in the setup).
fs::path InstalledByEntry(const Game& game) {
  // Not in a test run on stand-in data (--documents with --offline, as maintainer/test/hub_keys.ps1 starts
  // it): then only the games folder counts. Before, a test found the PC's installed Trap Team by its entry
  // and wrote a key page's keys into that real settings file (2026-11-26). --documents alone (a copy to
  // try) still finds the installed games (code review t19b: a game installed in a folder of its own was
  // gone then).
  if (DocumentsMoved() && Offline()) return {};
#ifdef _WIN32
  const std::wstring key = L"Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\" +
                           PathFromUtf8(game.app_id).wstring() + L"_is1";
  for (HKEY root : {HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE}) {
    wchar_t value[MAX_PATH * 2] = L"";
    DWORD size = sizeof(value);
    if (RegGetValueW(root, key.c_str(), L"InstallLocation", RRF_RT_REG_SZ, nullptr, value, &size) ==
        ERROR_SUCCESS) {
      const fs::path exe = fs::path(value) / game.exe;
      if (IsFile(exe)) return exe;
    }
  }
#else
  const fs::path exe = DefaultGamesRoot() / PathFromUtf8(game.app_name) / game.exe;
  if (IsFile(exe)) return exe;
#endif
  return {};
}

// The game in the games folder: <folder>\<app name>, <folder>\<repo>, the folder itself, then any
// folder up to two levels down that holds its exe (folders named as the owner likes).
fs::path FindInGamesFolder(const Game& game, const fs::path& folder) {
  for (const fs::path& p :
       {folder / PathFromUtf8(game.app_name) / game.exe, folder / game.repo / game.exe, folder / game.exe}) {
    if (IsFile(p)) return p;
  }
  std::error_code ec;
  for (fs::directory_iterator it(folder, fs::directory_options::skip_permission_denied, ec), end; it != end;
       it.increment(ec)) {
    if (ec) break;
    std::error_code type_ec;
    if (!it->is_directory(type_ec)) continue;
    // An update's staging and rollback folders (games.cpp StartGameInstall) hold a copy of the game.
    if (PathUtf8(it->path().filename()).starts_with('.')) continue;
    if (IsFile(it->path() / game.exe)) return it->path() / game.exe;
    for (fs::directory_iterator inner(it->path(), fs::directory_options::skip_permission_denied, type_ec), stop;
         inner != stop; inner.increment(type_ec)) {
      if (type_ec) break;
      std::error_code inner_ec;
      if (!inner->is_directory(inner_ec)) continue;
      if (PathUtf8(inner->path().filename()).starts_with('.')) continue;
      if (IsFile(inner->path() / game.exe)) return inner->path() / game.exe;
    }
  }
  return {};
}

fs::path FindExe(const Game& game, const fs::path& launcher_dir,
                 const std::unordered_map<std::string, std::string>& ini, const fs::path& games_folder,
                 bool& copied) {
  copied = false;
#ifdef __ANDROID__
  // Only the app's own package folder: Android loads a game's libraries from nowhere else.
  (void)launcher_dir;
  (void)ini;
  (void)games_folder;
  const fs::path exe = AndroidPackageDir(game) / game.exe;
  return IsFile(exe) && IsFile(AndroidPackageDir(game) / "libmain.so") ? exe : fs::path();
#endif
  if (auto it = ini.find(game.key); it != ini.end() && !it->second.empty()) {
    fs::path p = PathFromUtf8(it->second);
    if (fs::is_directory(p)) p /= game.exe;
    if (IsFile(p)) return p;
  }
  // Portable (#47): the stick's own copy before one this PC has set up.
  const bool portable = !skylanders::PortableFolder().empty();
  if (!portable) {
    if (fs::path p = InstalledByEntry(game); !p.empty()) return p;
  }
  if (!games_folder.empty()) {
    if (fs::path p = FindInGamesFolder(game, games_folder); !p.empty()) {
      // No uninstall entry points there (InstalledByEntry came first), or one of another PC.
      copied = portable ? InstalledByEntry(game) != p : true;
      return p;
    }
  }
  if (portable) {
    if (fs::path p = InstalledByEntry(game); !p.empty()) return p;
  }
  // A test run on stand-in data (--documents with --offline): only the games folder, as in InstalledByEntry.
  // The installs folder (the known LocalAppData folder: a test's scratch LOCALAPPDATA doesn't move it) and the
  // developer layout below hold real games; on 2026-12-14 a co-op host test started the PC's installed Trap Team.
  if (DocumentsMoved() && Offline()) return {};
  const fs::path installed = DefaultGamesRoot() / PathFromUtf8(game.app_name) / game.exe;
  if (IsFile(installed)) return installed;
  for (const fs::path& p : {launcher_dir / game.exe, launcher_dir / game.repo / game.exe,
                            launcher_dir / game.app_name / game.exe}) {
    if (IsFile(p)) return p;
  }
  // A developer's layout: the repositories side by side, <repo>/<repo>/out/build/...
  for (fs::path dir = launcher_dir; !dir.empty(); dir = dir.parent_path()) {
    for (const fs::path& p : {dir / game.repo / game.repo / kBuildDir / game.exe,
                              dir / game.repo / kBuildDir / game.exe,
                              dir / "tsapZ" / game.repo / kBuildDir / game.exe}) {
      if (IsFile(p)) return p;
    }
    if (dir == dir.parent_path()) break;
  }
  return {};
}

// Whether "Each on their own copy" is there at all: the host's choice, and a guest telling the host that it can do it.
// Off, it isn't released yet: the option in SuperChargers' exe alone would offer it to everybody who has that version.
constexpr bool kOwnCopiesOffered = false;

// The option's name in the program's text; the file in parts of 1 MB. Not online_party_folder: SuperChargers 0.11.0-beta.5
// has that one already, but there the guest could hang at the first level.
bool KnowsOwnCopies(const fs::path& exe) {
  constexpr std::string_view kOption = "online_party_hold";
  std::ifstream in(exe, std::ios::binary);
  std::string part(size_t(1) << 20, '\0');
  size_t kept = 0;  // the end of the part before, in case the name lies across
  while (in) {
    in.read(part.data() + kept, std::streamsize(part.size() - kept));
    const size_t have = kept + size_t(in.gcount());
    if (std::string_view(part.data(), have).find(kOption) != std::string_view::npos) return true;
    kept = std::min(have, kOption.size() - 1);
    std::memmove(part.data(), part.data() + have - kept, kept);
  }
  return false;
}

}  // namespace

const std::vector<Game>& AllGames() { return kGames; }

int GameForDisc(const XexId& xex) { return GameForDiscIn(AllGames(), xex); }

int GameForTitleId(uint32_t title_id) { return GameForTitleIdIn(AllGames(), title_id); }

fs::path g_install_dir;  // --install_dir, or "library" in coreoflight.ini

void FindGames(std::vector<Found>& found, const fs::path& launcher_dir) {
  const auto ini = ReadIni(launcher_dir / kConfigFile);
  if (auto it = ini.find("figures"); it != ini.end()) g_figures_dir = PathFromUtf8(it->second);
  if (auto it = ini.find("library"); it != ini.end() && g_install_dir.empty()) g_install_dir = FolderFromStored(it->second);
  const fs::path games_folder = g_install_dir.empty() && !skylanders::PortableFolder().empty() ? GamesFolder() : g_install_dir;
  found = std::vector<Found>(kGames.size());
  for (size_t i = 0; i < kGames.size(); ++i) {
    found[i].exe = FindExe(kGames[i], launcher_dir, ini, games_folder, found[i].copied);
    if (found[i].exe.empty()) continue;
#ifdef __ANDROID__
    // The disc in the games folder the player chose (shared storage or a microSD card), or "<key>_rom = <folder>".
    found[i].workdir = InstallFolder(kGames[i]);
    found[i].rom = found[i].workdir / "rom";
    if (auto it = ini.find(std::string(kGames[i].key) + "_rom"); it != ini.end() && !it->second.empty()) {
      found[i].rom = PathFromUtf8(it->second);
    } else if (!IsFile(found[i].rom / "default.xex")) {
      // The disc Core of Light set up in a games folder chosen before (the player picked another one since).
      if (const fs::path kept = RememberedDiscCopy(kGames[i]); !kept.empty() && IsFile(kept / "default.xex")) {
        found[i].rom = kept;
        found[i].workdir = kept.parent_path();
      }
    }
#else
    FindRom(found[i].exe, found[i].workdir, found[i].rom);
#endif
    // ssarecompiled.exe reads ssarecomp.toml next to it.
    found[i].settings = ReadIni(found[i].exe.parent_path() / (UserDataName(found[i].exe) + ".toml"));
  }
  for (size_t i = 0; i < kGames.size(); ++i) {
    if (found[i].exe.empty()) continue;
    found[i].disc = DiscState::kChecking;
    // The thread keeps its own copy of what it needs and of the result (the vector may be
    // replaced meanwhile).
    // SuperChargers only: the one game with an online co-op of its own that works without Activision's servers.
    const fs::path own_exe = std::string_view(kGames[i].key) == "superchargers" ? found[i].exe : fs::path();
    std::thread([result = found[i].disc.shared(), xex = found[i].rom / "default.xex", i, own = found[i].own_copies, own_exe] {
      if (kOwnCopiesOffered && !own_exe.empty() && KnowsOwnCopies(own_exe)) own->store(true);
      if (!IsFile(xex)) {
        result->store(DiscState::kMissing);
        return;
      }
      std::ifstream in(xex, std::ios::binary);
      const std::vector<char> data((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
      result->store(IsGameDisc(kGames[i], IdentifyXex(data.data(), data.size())) ? DiscState::kMatches
                                                                                 : DiscState::kOther);
    }).detach();
  }
}

bool GameRuns(const Found& game, const Profile& profile) {
  const fs::path folder = profile.root / GameFolderName(game.exe);
  return skylanders::FindDataFolderHolder(folder).held || skylanders::FindDataFolderHolder(fs::path(folder) += " Update").held;
}

bool GameRuns(const Found& game) { return GameRuns(game, ActiveProfile()); }

bool StartGame(const Found& game, std::string& error, void** process, const std::vector<std::string>& more) {
  // The active profile's own user data (profiles.h); nothing for the main profile. Started from
  // here, the game's F4 menu leaves out the graphics and start-up settings: they are on its card
  // (skylanders-portal settings_menu.h, #10).
  std::vector<std::string> args = ProfileArgs(game.exe);
#ifndef __ANDROID__
  args.emplace_back("--started_by_launcher=true");
#endif
  // Android: not passed. The game's own menu keeps its graphics page and "Restart the game" (the app's
  // RestartActivity starts it again with the same intent); both edit the settings file the card shows.
  // The profile's name as the player's gamertag, where a game shows one (the SDK's user_name).
  if (const std::string name = PlayerName(ActiveProfile()); !name.empty()) args.push_back("--user_name=" + name);
  args.insert(args.end(), more.begin(), more.end());
#ifdef __ANDROID__
  // In the app's ":game" process (de.pixdel.ssarecomp.SSAActivity): its libraries from its package folder, its
  // disc, its data in Documents/Skylanders/<game> (the figures next to it, the same for every game) and its settings
  // file next to its code, as the launcher's game settings edit it.
  std::string key;
  for (const Game& g : kGames) {
    if (game.exe.filename() == g.exe) key = g.key;
  }
  fs::path user_data = SkylandersDir() / GameFolderName(game.exe);
  std::vector<std::string> rest;
  for (const std::string& a : args) {
    if (a.starts_with("--user_data_root=")) {
      user_data = PathFromUtf8(a.substr(17));
    } else {
      rest.push_back(a);
    }
  }
  const fs::path config = game.exe.parent_path() / (UserDataName(game.exe) + ".toml");
  // The games' own menus a size larger than their Android default (Large, 1.15) on a handheld's screen: "Very
  // large", until the player picks a size in the game's menu or on its card.
  const auto current = ReadIni(config);
  if (!current.contains("menu_scale")) WriteGameSetting(config, "UI", "menu_scale", "float", "1.3");
  // A game with no language set follows the device's language (a handheld is often set to English); the launcher's
  // own language is the player's choice, so a game nobody set one for starts in that one (German or English,
  // which every game has).
  if (!current.contains("language")) {
    WriteGameSetting(config, "Game", "language", "string", HubGerman(LoadHubSettings()) ? "german" : "english");
  }
  // Tests: extra start options from "test_args.txt" in the game's data folder (one "--name=value" a line), as
  // the settings file is out of reach in the app's own storage.
  if (std::ifstream extra(user_data / "test_args.txt"); extra) {
    for (std::string line; std::getline(extra, line);) {
      while (!line.empty() && (line.back() == '\r' || line.back() == ' ')) line.pop_back();
      if (line.starts_with("--")) rest.push_back(line);
    }
  }
  if (!android::StartGame(key, game.exe.parent_path(), game.rom, user_data, config, rest, error)) return false;
  *process = AndroidGameHandle();
  return true;
#endif
  void* spawned = SpawnProcess(game.exe, args, game.workdir);
  if (!spawned) {
    error = LastSystemError();
    return false;
  }
  *process = spawned;
  return true;
}

void* TakeRunningGame(const Found& game, bool& running) {
#ifdef __ANDROID__
  // One game at a time, in the app's ":game" process; its handle watches that process.
  (void)game;
  running = android::GameRunning();
  return running ? AndroidGameHandle() : nullptr;
#else
  // The folder the game itself claims: --user_data_root from ProfileArgs, else its own default, which is the main
  // profile's root (SkylandersDir) and the game's folder name there. A title update's exe (Imaginators) claims
  // "<folder> Update" beside it, and the normal exe lets its own claim go when it hands over to that one.
  const fs::path folder = ActiveProfile().root / GameFolderName(game.exe);
  skylanders::DataFolderHolder holder = skylanders::FindDataFolderHolder(folder);
  if (!holder.held) holder = skylanders::FindDataFolderHolder(fs::path(folder) += " Update");
  running = holder.held;
  if (!holder.held || !holder.pid) return nullptr;
#ifdef _WIN32
  // What the launcher's watch needs: its id, its end and its exit code.
  HANDLE process = OpenProcess(SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, holder.pid);
  if (!process) return nullptr;
  // Its window: the games draw into an SDL window ("SDL_app").
  struct Find {
    DWORD pid;
    HWND window;
  } find{holder.pid, nullptr};
  EnumWindows(
      [](HWND hwnd, LPARAM p) -> BOOL {
        auto* f = reinterpret_cast<Find*>(p);
        DWORD owner = 0;
        GetWindowThreadProcessId(hwnd, &owner);
        wchar_t name[32] = L"";
        if (owner != f->pid || !GetClassNameW(hwnd, name, 32) || std::wcscmp(name, L"SDL_app") != 0) return TRUE;
        f->window = hwnd;
        return FALSE;
      },
      reinterpret_cast<LPARAM>(&find));
  // Without its window the copy is on its way out (a slow save, Wine hanging on exit, the old process of an F4
  // restart): taken, the launcher would hide and wait for a process with no window to come back on (code review
  // 2026-12-15). So the start goes the normal way: the new copy's own guard waits the old one out, or says it hangs.
  if (!find.window) {
    CloseHandle(process);
    running = false;
    return nullptr;
  }
  // To the front, out of the taskbar if minimized. The launcher is the foreground program (the press that started
  // this), so Windows lets it hand that on.
  if (IsIconic(find.window)) ShowWindow(find.window, SW_RESTORE);
  SetForegroundWindow(find.window);
  return process;
#else
  return nullptr;
#endif
#endif  // __ANDROID__
}

void SetInstallDir(const fs::path& dir) { g_install_dir = dir; }

namespace {

#ifdef _WIN32
// Volume and file id of a folder, to tell whether two paths are the same folder.
bool FolderId(const fs::path& dir, BY_HANDLE_FILE_INFORMATION& info) {
  const HANDLE h = CreateFileW(dir.c_str(), 0, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE, nullptr,
                               OPEN_EXISTING, FILE_FLAG_BACKUP_SEMANTICS, nullptr);
  if (h == INVALID_HANDLE_VALUE) return false;
  const bool ok = GetFileInformationByHandle(h, &info) != 0;
  CloseHandle(h);
  return ok;
}
#endif

}  // namespace

fs::path RealFolder(const fs::path& dir) {
#ifdef _WIN32
  if (WineVersion().empty()) return dir;
  const std::wstring text = dir.wstring();
  std::wstring lower = text;
  std::transform(lower.begin(), lower.end(), lower.begin(), [](wchar_t c) { return wchar_t(std::towlower(c)); });
  if (!lower.starts_with(L"z:\\home\\")) return dir;
  const fs::path real = fs::path(L"Z:\\var\\home\\" + text.substr(8));
  BY_HANDLE_FILE_INFORMATION a = {}, b = {};
  if (!FolderId(dir, a) || !FolderId(real, b)) return dir;
  const bool same = a.dwVolumeSerialNumber == b.dwVolumeSerialNumber && a.nFileIndexHigh == b.nFileIndexHigh &&
                    a.nFileIndexLow == b.nFileIndexLow;
  return same ? real : dir;
#else
  return dir;
#endif
}

fs::path GamesFolder() {
  if (!g_install_dir.empty()) return g_install_dir;
  // Portable (#47): the games next to Core of Light as well.
  if (const fs::path portable = skylanders::PortableFolder(); !portable.empty()) return portable / "Games";
  return DefaultGamesRoot();
}

bool GamesFolderChosen() { return !g_install_dir.empty(); }

fs::path InstallFolder(const Game& game) { return GamesFolder() / PathFromUtf8(game.app_name); }

std::string SetupVersion(const Game& game, const fs::path& setup) {
  const std::string stem = setup.stem().string();
  const std::string prefix = std::string(game.repo) + "Setup-";
  if (stem.starts_with(prefix)) return stem.substr(prefix.size());

  constexpr std::string_view kTarSuffix = COL_GAME_PACKAGE_SUFFIX;
  const std::string filename = PathUtf8(setup.filename());
  const std::string tar_prefix = std::string(game.repo) + "-";
  if (filename.ends_with(kTarSuffix) && filename.starts_with(tar_prefix) &&
      filename.size() > tar_prefix.size() + kTarSuffix.size()) {
    return filename.substr(tar_prefix.size(), filename.size() - tar_prefix.size() - kTarSuffix.size());
  }
  return {};
}

std::string InstalledVersion(const Game& game, const fs::path& exe) {
#ifdef _WIN32
  const std::wstring key = L"Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\" +
                           PathFromUtf8(game.app_id).wstring() + L"_is1";
  for (HKEY root : {HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE}) {
    wchar_t location[MAX_PATH * 2] = L"", version[128] = L"";
    DWORD size = sizeof(location), vsize = sizeof(version);
    if (RegGetValueW(root, key.c_str(), L"InstallLocation", RRF_RT_REG_SZ, nullptr, location, &size) !=
        ERROR_SUCCESS) {
      continue;
    }
    std::error_code ec;
    if (!fs::equivalent(fs::path(location) / game.exe, exe, ec)) continue;
    if (RegGetValueW(root, key.c_str(), L"DisplayVersion", RRF_RT_REG_SZ, nullptr, version, &vsize) ==
        ERROR_SUCCESS) {
      const std::u8string u8 = fs::path(version).u8string();
      return std::string(u8.begin(), u8.end());
    }
  }
#else
  (void)game;
  if (exe.empty()) return {};
  std::ifstream in(exe.parent_path() / ".coreoflight-version");
  std::string line;
  if (std::getline(in, line)) return Trim(line);
#endif
  return {};
}

fs::path FindSetup(const Game& game, const fs::path& launcher_dir) {
  // The setup/archive of a folder with the highest version (then the newest).
  auto newest = [&](const fs::path& dir) {
    fs::path best;
    std::string best_version;
    fs::file_time_type best_time{};
    std::error_code ec;
#ifdef _WIN32
    const std::string prefix = std::string(game.repo) + "Setup-";
#else
    const std::string prefix = std::string(game.repo) + "-";
#endif
    for (const auto& entry : fs::directory_iterator(dir, ec)) {
      const std::string name = PathUtf8(entry.path().filename());
#ifdef _WIN32
      if (!name.starts_with(prefix) || entry.path().extension() != ".exe") continue;
#else
      if (!name.starts_with(prefix) || !name.ends_with(COL_GAME_PACKAGE_SUFFIX)) continue;
#endif
      const std::string version = SetupVersion(game, entry.path());
      const auto t = entry.last_write_time(ec);
      const bool better = best.empty() ||
                          (version.empty() != best_version.empty()
                               ? !version.empty()
                               : (VersionLess(best_version, version) ||
                                  (!VersionLess(version, best_version) && t > best_time)));
      if (better) {
        best = entry.path();
        best_version = version;
        best_time = t;
      }
    }
    return best;
  };
#ifdef __ANDROID__
  // A package the player put into Download (or Download/CoreOfLight) by hand, and the launcher's own downloads: the
  // newest of them all (an old one left in one folder must not hide a newer one in another).
  fs::path best_of_all;
  std::string best_of_all_version;
  for (const fs::path& d : {launcher_dir / "games", android::SharedStorage() / "Download" / "CoreOfLight",
                            android::SharedStorage() / "Download", DownloadsDir()}) {
    const fs::path p = newest(d);
    if (p.empty()) continue;
    const std::string version = SetupVersion(game, p);
    if (best_of_all.empty() || VersionLess(best_of_all_version, version)) {
      best_of_all = p;
      best_of_all_version = version;
    }
  }
  return best_of_all;
#endif
  if (fs::path p = newest(launcher_dir / "games"); !p.empty()) return p;
  // A developer's layout: the repositories side by side.
  for (fs::path dir = launcher_dir; !dir.empty(); dir = dir.parent_path()) {
#ifdef _WIN32
    if (fs::path p = newest(dir / game.repo / game.repo / "installer" / "Output"); !p.empty()) return p;
#else
    for (const fs::path& d : {dir / game.repo / game.repo / "dist", dir / game.repo / "dist",
                              dir / "tsapZ" / game.repo / "dist"}) {
      if (fs::path p = newest(d); !p.empty()) return p;
    }
#endif
    if (dir == dir.parent_path()) break;
  }
  return {};
}

namespace {

fs::path SetupLog(size_t game) {
  return TempDir() / "CoreOfLight" / (std::string(kGames[game].key) + "-setup.log");
}

}  // namespace

bool StartGameInstall(size_t game, const fs::path& setup, std::string_view language_setting, void** process,
                      bool update, const fs::path& dir) {
  if (game >= kGames.size() || setup.empty()) return false;
  const fs::path log = SetupLog(game);
  std::error_code ec;
  fs::create_directories(log.parent_path(), ec);
  fs::remove(log, ec);
  // The screen's own size for the game's window, its settings at 2x (the "Quality" preset), or at
  // 1x in handheld mode (handheld.h, #39) and on a weak graphics card (gpu_tier.h), the portal on
  // Automatic (hybrid, the games' default). At 1x the setup also writes the 3D scene's size, so the
  // game starts with its preset "Performance", or "Fastest" on slow graphics inside the processor.
  // Only a new setup writes these: the setup never overwrites a settings file.
  const bool light = g_handheld_active || DetectGpu().weak;
#ifdef __ANDROID__

  (void)light;
  (void)dir;
  // The package's files into a fresh folder next to the game's, then swapped in: a failed or broken package leaves
  // the installed game as it was. The game's settings file (next to its code) is kept.
  const Game g = kGames[game];
  const std::string version = SetupVersion(g, setup);
  *process = AndroidTaskHandle([g, setup, log, version, update] {
    auto fail = [&](const std::string& why) {
      std::ofstream(log, std::ios::app) << "ROM: " << why << "\n";
      return 1;
    };
    // Never under a running game: its process (":game") loads the libraries from this folder. The launcher's own
    // record of a running game is gone when Android ended the launcher's process meanwhile, so ask Android.
    if (android::GameRunning()) return fail("a game is running: quit it first, then install again");
    const fs::path target = AndroidPackageDir(g);
    const fs::path stage = WithPathSuffix(target, ".new"), old = WithPathSuffix(target, ".old");
    std::error_code ec;
    fs::remove_all(stage, ec);
    fs::remove_all(old, ec);
    std::string error;
    if (!ExtractZip(setup, stage, nullptr, error)) {
      fs::remove_all(stage, ec);
      return fail("the package couldn't be unpacked: " + error);
    }
    if (!IsFile(stage / "libmain.so")) {
      fs::remove_all(stage, ec);
      return fail("the package has no libmain.so (not an Android package of this game?)");
    }
    std::ofstream(stage / g.exe) << version << "\n";
    std::ofstream(stage / ".coreoflight-version") << version << "\n";
    const fs::path toml = target / (UserDataName(fs::path(g.exe)) + ".toml");
    if (IsFile(toml)) {
      fs::copy_file(toml, stage / toml.filename(), fs::copy_options::overwrite_existing, ec);
    } else if (const fs::path kept = KeptSettingsFile(g); IsFile(kept)) {
      // Installed again after "Remove game": the settings it had.
      fs::copy_file(kept, stage / toml.filename(), fs::copy_options::overwrite_existing, ec);
    } else {
      // A first installation starts with the best picture (the owner, 2026-12-08: the game's own scene size,
      // a native renderer, 30 FPS as on the console); the player turns it down in the settings if the device
      // can't keep up. The same names in all four games.
      const fs::path first = stage / toml.filename();
      WriteGameSetting(first, "Graphics", "frame_rate_limit", "int", "30");
      WriteGameSetting(first, "Graphics", "scene_size", "string", "");
      // tsapZ's New Vulkan in all four (2026-12-27): on the Ayn Thor about as fast as NativeXRenderer, in Spyro's
      // Adventure since its package 0.5.4. The tip before a game starts recommends it too (RendererHintFor, launcher_ui.cpp).
      WriteGameSetting(first, "GPU", "gpu_backend", "string", "native");
      // An own graphics driver chosen in the launcher settings (drivers.h) draws this game too.
      if (!InstalledDriverName().empty()) WriteGameSetting(first, "UI/Vulkan", "vulkan_driver_choice", "string", "custom");
    }
    if (fs::exists(target, ec)) fs::rename(target, old, ec);
    if (ec) return fail("the installed game couldn't be replaced: " + ec.message());
    fs::rename(stage, target, ec);
    if (ec) {
      std::error_code back;
      fs::rename(old, target, back);
      return fail("the new version couldn't be put in place: " + ec.message());
    }
    fs::remove_all(old, ec);
    fs::create_directories(InstallFolder(g), ec);
    HubLog(std::string("install: ") + g.key + " " + version + (update ? " (update)" : "") + " from " + PathUtf8(setup));
    return 0;
  });
  return true;
#elif defined(_WIN32)
  const int w = GetSystemMetrics(SM_CXSCREEN), h = GetSystemMetrics(SM_CYSCREEN);
  // No desktop shortcut per game: the launcher is where they start (the setup's own wizard still
  // offers one when run by hand).
  std::vector<std::string> args = {
      "/VERYSILENT",
      "/SUPPRESSMSGBOXES",
      "/NORESTART",
      "/NOCANCEL",
      "/MERGETASKS=!desktopicon",
      "/NOROM=1",
      "/PORTAL=hybrid",
      light ? "/SCALE=1" : "/SCALE=2",
      std::string("/LANGUAGE=") + SetupLanguage(language_setting),
      "/RESOLUTION=" + std::to_string(w) + "x" + std::to_string(h),
      "/LOG=" + PathUtf8(log),
  };
  // An update goes where the game is (its exe's folder: the setup's entry would know it, a copied
  // game has none); a new install into the games folder when one is set.
  if (update && !dir.empty()) {
    args.push_back("/DIR=" + PathUtf8(dir));
  } else if (!g_install_dir.empty() && !update) {
    args.push_back("/DIR=" + PathUtf8(g_install_dir / PathFromUtf8(kGames[game].app_name)));
  }
  void* spawned = SpawnProcess(setup, args, setup.parent_path(), true);
  if (!spawned) return false;
  *process = spawned;
  return true;
#else
  int w = 1920, h = 1080;
  SDL_Rect bounds{};
  if (const SDL_DisplayID display = SDL_GetPrimaryDisplay(); display && SDL_GetDisplayBounds(display, &bounds)) {
    if (bounds.w > 0 && bounds.h > 0) {
      w = bounds.w;
      h = bounds.h;
    }
  }
  const fs::path dest_dir = update && !dir.empty() ? dir : InstallFolder(kGames[game]);
  const std::string toml_name = UserDataName(fs::path(kGames[game].exe)) + ".toml";
  const std::string version = SetupVersion(kGames[game], setup);
  const std::string resolution = std::to_string(w) + "x" + std::to_string(h);
  std::vector<std::string> args = {
      "-c",
      kGameInstallScript,
      "coreoflight-install",
      PathUtf8(setup),
      PathUtf8(dest_dir),
      toml_name,
      version,
      light ? "1" : "2",
      SetupLanguage(language_setting),
      resolution,
      PathUtf8(log),
      kGames[game].exe,
      // "Fastest"'s scene size, each game's own (its settings_pages.cpp); empty: "Performance".
      !light || !SlowIntegratedGraphics(DetectGpu()) ? ""
      : std::string_view(kGames[game].key) == "ssa"  ? "1024x576"
                                                     : "960x544",
  };
  void* spawned = SpawnProcess("/bin/sh", args, setup.parent_path(), true);
  if (!spawned) return false;
  *process = spawned;
  return true;
#endif
}

#ifdef __ANDROID__
fs::path AndroidPackageDir(const Game& game) { return android::FilesDir() / "installed" / game.key; }

namespace {

// Where Core of Light set up each game's disc ("<key> = <rom folder>"): found again after the player chose
// another games folder, and the only discs "Remove game" deletes besides the one in the current games folder.
fs::path DiscCopiesFile() { return android::FilesDir() / "disc_copies.ini"; }

void WriteDiscCopies(const std::unordered_map<std::string, std::string>& copies) {
  std::error_code ec;
  const fs::path file = DiscCopiesFile(), temp = WithPathSuffix(file, ".tmp");
  {
    std::ofstream out(temp, std::ios::trunc);
    out << "# Core of Light: the disc copies it set up (Remove game deletes these)\n";
    for (const auto& [key, path] : copies) out << key << " = " << path << "\n";
  }
  fs::rename(temp, file, ec);
}

}  // namespace

fs::path RememberedDiscCopy(const Game& game) {
  const auto copies = ReadIni(DiscCopiesFile());
  const auto it = copies.find(game.key);
  return it == copies.end() || it->second.empty() ? fs::path() : PathFromUtf8(it->second);
}

void RememberDiscCopy(const Game& game, const fs::path& rom) {
  auto copies = ReadIni(DiscCopiesFile());
  copies[game.key] = PathUtf8(rom);
  WriteDiscCopies(copies);
}

fs::path KeptSettingsFile(const Game& game) {
  return android::FilesDir() / "kept_settings" / (UserDataName(fs::path(game.exe)) + ".toml");
}

fs::path InstallRootFile() { return android::FilesDir() / "install_root.txt"; }
#endif

void FinishRemovals() {
#ifdef __ANDROID__
  // A removed game's disc copy is deleted in the background (RemoveGame); when the app was closed meanwhile, the rest
  // ("rom.removing", up to 8 GB) is still there. Deleted now, in the background again.
  std::vector<fs::path> left;
  std::error_code ec;
  for (const Game& g : AllGames()) {
    const fs::path trash = WithPathSuffix(InstallFolder(g) / "rom", ".removing");
    if (fs::is_directory(trash, ec)) left.push_back(trash);
  }
  if (left.empty()) return;
  std::thread([left] {
    for (const fs::path& trash : left) {
      std::error_code e;
      fs::remove_all(trash, e);
      HubLog("remove: deleted what was left of " + PathUtf8(trash) + (e ? " (" + e.message() + ")" : std::string()));
    }
  }).detach();
#endif
}

bool RemoveGame(size_t game, const Found& found, std::string& error, bool german) {
#ifdef __ANDROID__
  if (game >= kGames.size()) return false;
  const Game& g = kGames[game];
  // Not under a running game (its process loads the code from the package folder and reads the disc).
  if (android::GameRunning()) {
    error = german ? "ein Spiel l\xC3\xA4uft noch, erst beenden" : "a game is still running, quit it first";
    return false;
  }
  std::error_code ec;
  // The disc copy Core of Light made only: the one in the game's folder in the games folder, or the one it set up
  // in a games folder chosen before (disc_copies.ini). Never a folder elsewhere: "<key>_rom" may point at the
  // player's own copy, which another app may use too.
  const fs::path remembered = RememberedDiscCopy(g);
  auto same = [](const fs::path& a, const fs::path& b) {
    std::error_code e;
    return !a.empty() && !b.empty() && fs::equivalent(a, b, e);
  };
  const bool own_copy = same(found.rom, InstallFolder(g) / "rom") || same(found.rom, remembered);
  // First the disc out of the way (a rename, at once; its files are deleted in the background, 8 GB take a while
  // on a microSD card): when that fails nothing is removed yet.
  fs::path trash;
  if (own_copy && fs::is_directory(found.rom, ec)) {
    trash = WithPathSuffix(found.rom, ".removing");
    fs::remove_all(trash, ec);
    fs::rename(found.rom, trash, ec);
    if (ec) {
      error = (german ? "die Disc-Kopie lie\xC3\x9F sich nicht l\xC3\xB6schen: " : "the disc copy couldn't be deleted: ") +
              ec.message();
      return false;
    }
  }
  // The game's settings, for when it is installed again (StartGameInstall).
  const fs::path package = AndroidPackageDir(g);
  const fs::path toml = package / (UserDataName(fs::path(g.exe)) + ".toml");
  if (IsFile(toml)) {
    fs::create_directories(KeptSettingsFile(g).parent_path(), ec);
    fs::copy_file(toml, KeptSettingsFile(g), fs::copy_options::overwrite_existing, ec);
  }
  for (const fs::path& dir : {package, WithPathSuffix(package, ".new"), WithPathSuffix(package, ".old")}) {
    fs::remove_all(dir, ec);
  }
  if (fs::exists(package, ec)) {
    error = german ? "der Code des Spiels lie\xC3\x9F sich nicht l\xC3\xB6schen" : "the game's code couldn't be deleted";
    if (!trash.empty()) fs::rename(trash, found.rom, ec);  // as it was
    return false;
  }
  if (!trash.empty()) {
    auto copies = ReadIni(DiscCopiesFile());
    copies.erase(g.key);
    WriteDiscCopies(copies);
    std::thread([trash] {
      std::error_code e;
      fs::remove_all(trash, e);
      fs::remove(trash.parent_path(), e);  // the game's folder in the games folder, when nothing else is in it
    }).detach();
  }
  HubLog(std::string("removed: ") + g.key + (trash.empty() ? "" : " and its disc copy") + " (saves and figures kept)");
  return true;
#else
  (void)game;
  (void)found;

  error = "only Core of Light for Android removes games itself";
  return false;
#endif
}

std::string GameInstallError(size_t game) {
  if (game >= kGames.size()) return {};
  std::ifstream in(SetupLog(game));
  std::string line, found;
  while (std::getline(in, line)) {
    if (const size_t at = line.find("ROM: "); at != std::string::npos) found = line.substr(at + 5);
  }
  return found;
}

fs::path PicturesDir(size_t game) {
  if (game >= kGames.size()) return {};
  return MainFiguresDir().parent_path() / "Pictures" / PathFromUtf8(kGames[game].name_en);
}

namespace {
// Which build of the game was asked for its pictures last: the size and the time of its exe.
std::string BuildMark(const Found& found) {
  std::error_code ec;
  const auto size = fs::file_size(found.exe, ec);
  if (ec) return {};
  const auto time = fs::last_write_time(found.exe, ec);
  if (ec) return {};
  return std::to_string(size) + " " + std::to_string(static_cast<long long>(time.time_since_epoch().count()));  // 128 bits wide in the NDK
}
}  // namespace

bool PicturesBehind(size_t game, const Found& found) {
#ifdef __ANDROID__
  // A game can't run hidden here (an activity, not a program); it writes its pictures while it is played.
  return false;
#else
  if (game >= kGames.size()) return false;
  const fs::path dir = PicturesDir(game);
  std::error_code ec;
  bool missing = false;
  for (const skylanders::portal::SkylanderInfo& sky : skylanders::portal::AllSkylanders()) {
    if (sky.game != kGames[game].name_en || sky.category != "Items") continue;
    if (fs::exists(dir / (std::to_string(sky.id) + "-" + std::to_string(sky.variant) + ".png"), ec)) continue;
    missing = true;
    break;
  }
  if (!missing) return false;
  const std::string now = BuildMark(found);
  std::string asked;
  if (std::ifstream in(dir / "pictures-asked.txt"); in) std::getline(in, asked);
  return !now.empty() && asked != now;
#endif
}

void PicturesAsked(size_t game, const Found& found) {
  const std::string now = BuildMark(found);
  if (now.empty() || game >= kGames.size()) return;
  std::error_code ec;
  fs::create_directories(PicturesDir(game), ec);
  std::ofstream(PicturesDir(game) / "pictures-asked.txt", std::ios::trunc) << now;
}

fs::path TitleMusicFile(size_t game) {
  if (game >= kGames.size()) return {};
  return MainFiguresDir().parent_path() / "Pictures" / PathFromUtf8(kGames[game].name_en) / "title_music.wav";
}

namespace {

// A game built with the SDK's window_hidden (rexglue-sdk 1ac58ab) never shows its window for an
// export (checked: no visible window in 1115 polls, the export complete); older builds don't know
// the setting, so it is only passed where the game's runtime mentions it (the SDK's settings are
// in rexruntime next to the exe, not in the exe).
void AppendHiddenWindowFlag(const Found& found, std::vector<std::string>& args) {
  if (BinaryContainsString(found.exe.parent_path() / kRuntimeLibrary, "window_hidden")) {
    args.emplace_back("--window_hidden=true");
  }
}

// For the older builds: SW_HIDE in the start-up info hides only the first window a program shows;
// the games show theirs themselves once the picture is set up, so an export could come up as a
// tiny window with the game's intro (seen on a colleague's PC after a disc import, and closed as a
// strange pop-up). So the launcher hides every window of the export's process as soon as it is
// visible, for as long as the process runs (polled every 20 ms; it may flash for a moment).
void KeepWindowsHidden(void* process) {
#ifdef _WIN32
  HANDLE own = nullptr;
  HANDLE h = static_cast<HANDLE>(process);
  if (!DuplicateHandle(GetCurrentProcess(), h, GetCurrentProcess(), &own, SYNCHRONIZE, FALSE, 0)) return;
  const DWORD pid = GetProcessId(h);
  std::thread([own, pid] {
    while (WaitForSingleObject(own, 20) == WAIT_TIMEOUT) {
      EnumWindows(
          [](HWND hwnd, LPARAM wanted) -> BOOL {
            DWORD owner = 0;
            GetWindowThreadProcessId(hwnd, &owner);
            if (owner == DWORD(wanted) && IsWindowVisible(hwnd)) ShowWindow(hwnd, SW_HIDE);
            return TRUE;
          },
          LPARAM(pid));
    }
    CloseHandle(own);
  }).detach();
#else
  (void)process;
#endif
}

}  // namespace

bool StartTitleMusicExport(size_t game, const Found& found, void** process) {
  if (found.exe.empty() || !BinaryContainsString(found.exe, "export_title_music")) return false;
  const fs::path data = TempDir() / "CoreOfLight" / "title_music" / PathFromUtf8(UserDataName(found.exe));
  std::vector<std::string> args = {"--export_title_music=" + PathUtf8(TitleMusicFile(game)),
                                   "--user_data_root=" + PathUtf8(data), "--started_by_launcher=true"};
  AppendHiddenWindowFlag(found, args);
  void* spawned = SpawnProcess(found.exe, args, found.workdir, true);
  if (!spawned) return false;
  KeepWindowsHidden(spawned);
  *process = spawned;
  return true;
}

bool StartFigureCheck(const Found& found, const fs::path& list, void** process) {
  if (found.exe.empty() || !BinaryContainsString(found.exe, "check_figures")) return false;
  const fs::path data = TempDir() / "CoreOfLight" / "figure_check";
  std::vector<std::string> args = {"--check_figures=" + PathUtf8(list), "--user_data_root=" + PathUtf8(data),
                                   "--audio_mute=true", "--started_by_launcher=true"};
  AppendHiddenWindowFlag(found, args);
  void* spawned = SpawnProcess(found.exe, args, found.workdir, true);
  if (!spawned) return false;
  KeepWindowsHidden(spawned);
  *process = spawned;
  return true;
}

bool StartPictureExport(size_t game, const Found& found, void** process) {
  if (found.exe.empty() || !BinaryContainsString(found.exe, "export_pictures")) return false;
  const fs::path data = TempDir() / "CoreOfLight" / "pictures" / PathFromUtf8(UserDataName(found.exe));
  std::vector<std::string> args = {"--export_pictures=" + PathUtf8(PicturesDir(game)),
                                   "--user_data_root=" + PathUtf8(data),
                                   "--audio_mute=true",
                                   "--fullscreen=false",
                                   "--window_width=320",
                                   "--window_height=180",
                                   "--portal_mode=software",
                                   "--started_by_launcher=true"};
  AppendHiddenWindowFlag(found, args);
  void* spawned = SpawnProcess(found.exe, args, found.workdir, true);
  if (!spawned) return false;
  KeepWindowsHidden(spawned);
  *process = spawned;
  return true;
}

fs::path MainFiguresDir() {
  return g_figures_dir.empty() ? SkylandersDir() / "Figures" : g_figures_dir;
}

fs::path FiguresDir() { return ProfileFiguresDir(ActiveProfile()); }

// Spyro's Adventure has no picture of its adventure packs, Sparx, the Time Twister and Hidden Treasure (its port leaves
// the game's white signs and another chest for them, IsStandIn in its ui_images.cpp). The later games have one of each,
// so its own file for them counts last.
static bool OnlyASign(std::string_view game, uint16_t id) {
  return game == kGames[0].name_en && (id == 201 || id == 204 || id == 207 || (id >= 300 && id <= 304));
}

fs::path FigurePicture(uint16_t id, uint16_t variant, const std::string& game) {
  char name[32];
  std::snprintf(name, sizeof(name), "%u-%u.png", unsigned(id), unsigned(variant));
  // The figure's own game first (the owner's wish: each figure as its own game shows it; the games
  // themselves fill gaps from later games), then the newest game's. The pictures are the discs',
  // the same for every profile: the main profile's too.
  std::vector<std::string> games;
  if (!game.empty()) games.push_back(game);
  if (const auto* info = skylanders::portal::FindSkylander(id, variant); info && !OnlyASign(info->game, id)) {
    games.emplace_back(info->game);
  }
  for (size_t i = kGames.size(); i-- > 0;) games.emplace_back(kGames[i].name_en);
  const fs::path roots[] = {ProfilePicturesDir(ActiveProfile()), MainFiguresDir().parent_path() / "Pictures"};
  for (const std::string& from : games) {
    for (const fs::path& root : roots) {
      const fs::path p = root / PathFromUtf8(from) / name;
      if (IsFile(p)) return p;
    }
  }
  return {};
}

fs::path LastPlayedPicture() {
  // The portal menu's list (portal_menu.cpp RecentFile): a line per entry, newest first, its files parted by |. A figure's file
  // has its catalogue name unless the player renamed it; those are passed over.
  // Each game has its own list ("portal_menu_recent_p1_Giants.txt"), the one without a name is from before that: the newest.
  fs::path list;
  fs::file_time_type newest{};
  std::error_code ec;
  for (size_t i = 0; i <= kGames.size(); ++i) {
    const std::string game = i < kGames.size() ? std::string("_") + kGames[i].name_en : std::string();
    const fs::path file = FiguresDir() / PathFromUtf8("portal_menu_recent_p1" + game + ".txt");
    const fs::file_time_type time = fs::last_write_time(file, ec);
    if (!ec && (list.empty() || time > newest)) {
      list = file;
      newest = time;
    }
  }
  std::ifstream in(list);
  std::string line;
  for (int i = 0; i < 12 && std::getline(in, line); ++i) {
    if (!line.empty() && line.back() == '\r') line.pop_back();
    line = line.substr(0, line.find('|'));
    if (const size_t cut = line.find_last_of("/\\"); cut != std::string::npos) line = line.substr(cut + 1);
    if (const size_t dot = line.rfind('.'); dot != std::string::npos) line.resize(dot);
    for (const skylanders::portal::SkylanderInfo& sky : skylanders::portal::AllSkylanders()) {
      if (sky.name != line) continue;
      if (fs::path picture = FigurePicture(sky.id, sky.variant); !picture.empty()) return picture;
    }
  }
  return {};
}

std::vector<FigurePictures> FigurePicturesByGame() {
  // The folders read once each (asking FigurePicture for every figure there is would be thousands of file checks).
  std::vector<FigurePictures> pictures(kGames.size());
  const fs::path roots[] = {ProfilePicturesDir(ActiveProfile()), MainFiguresDir().parent_path() / "Pictures"};
  for (size_t i = 0; i < kGames.size(); ++i) {
    for (const fs::path& root : roots) {  // the profile's own picture first: the main one's doesn't replace it
      std::error_code ec;
      for (fs::directory_iterator it(root / PathFromUtf8(kGames[i].name_en), ec), end; !ec && it != end;
           it.increment(ec)) {
        unsigned id = 0, variant = 0;
        int read = 0;
        const std::string name = PathUtf8(it->path().filename());
        if (std::sscanf(name.c_str(), "%u-%u.png%n", &id, &variant, &read) != 2 || size_t(read) != name.size() ||
            id > 0xFFFF || variant > 0xFFFF) {
          continue;
        }
        pictures[i].emplace(std::pair{uint16_t(id), uint16_t(variant)}, it->path());
      }
    }
  }
  return pictures;
}

FigurePictures AllFigurePictures(const std::vector<FigurePictures>& by_game) {
  // FigurePicture's order: the figure's own game, then the newest game's.
  FigurePictures pictures;
  for (size_t i = std::min(by_game.size(), kGames.size()); i-- > 0;) {
    for (const auto& [key, path] : by_game[i]) {
      const auto* info = skylanders::portal::FindSkylander(key.first, key.second);
      if (info && info->game == kGames[i].name_en && !OnlyASign(info->game, key.first)) {
        pictures[key] = path;
      } else {
        pictures.emplace(key, path);
      }
    }
  }
  return pictures;
}

int CountFigures() {
  int count = 0;
  std::error_code ec;
  for (fs::recursive_directory_iterator it(FiguresDir(), ec), end; it != end; it.increment(ec)) {
    if (ec) break;
    if (it->is_regular_file(ec) && skylanders::portal::IsFigureFileName(it->path())) ++count;
  }
  return count;
}

}  // namespace coreoflight
