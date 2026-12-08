#include "saves.h"

#include <algorithm>
#include <cstdio>
#include <ctime>
#include <fstream>
#include <mutex>

#include "games.h"
#include "hub_log.h"
#include "platform.h"
#include "profiles.h"

namespace coreoflight {
namespace fs = std::filesystem;
namespace {

constexpr char kProfileFolder[] = "B13EBABEBABEBABE";  // the profile the games save as

fs::path Utf8Path(const std::string& s) { return PathFromUtf8(s); }

uint64_t FileTime(const fs::path& path) { return PathFileTimeTicks(path); }

// The newest file in a folder and below (copies keep their files' times).
uint64_t NewestFile(const fs::path& dir) {
  std::error_code ec;
  uint64_t newest = 0;
  for (fs::recursive_directory_iterator it(dir, ec), end; it != end; it.increment(ec)) {
    if (ec) break;
    if (it->is_regular_file(ec)) newest = std::max(newest, FileTime(it->path()));
  }
  return newest;
}

fs::path UserData(const Profile& p, const fs::path& exe) { return p.root / GameFolderName(exe); }

// The save folder and its header as the SDK's manifest names them, relative to the user data.
std::string RelativeSave(const SaveSlot& slot) {
  const fs::path title = slot.folder.parent_path().parent_path();
  return std::string(kProfileFolder) + "\\" + PathUtf8(title.filename()) + "\\00000001\\" +
         PathUtf8(slot.folder.filename());
}

std::string g_error;  // why the last copy failed (LastSaveError)

bool Failed(const std::error_code& ec, const fs::path& path) {
  const std::u8string u8 = path.filename().u8string();
  g_error = ec.message() + " (" + std::string(u8.begin(), u8.end()) + ")";
  return false;
}

// Every file and folder below `from` into `to` (made if missing), files overwritten.
bool CopyTree(const fs::path& from, const fs::path& to) {
  std::error_code ec;
  fs::create_directories(to, ec);
  if (ec) return Failed(ec, to);
  for (fs::recursive_directory_iterator it(from, ec), end; it != end; it.increment(ec)) {
    if (ec) return Failed(ec, from);
    const fs::path target = to / fs::relative(it->path(), from, ec);
    if (ec) return Failed(ec, it->path());
    if (it->is_directory(ec)) {
      fs::create_directories(target, ec);
    } else {
      fs::copy_file(it->path(), target, fs::copy_options::overwrite_existing, ec);
    }
    if (ec) return Failed(ec, it->path());
  }
  if (ec) return Failed(ec, from);
  return true;
}

std::string NowName() {
  const LocalDateTime t = NowLocalDateTime();
  char text[32];
  std::snprintf(text, sizeof(text), "%04d-%02d-%02d %02d-%02d-%02d", t.year, t.month, t.day, t.hour, t.minute,
                t.second);
  return text;
}

}  // namespace

std::string LastSaveError() { return g_error; }

fs::path BackupsDir(const Profile& p, const Game& game) {
  return SkylandersDir() / "Backups" / game.key / (p.id.empty() ? fs::path("main") : Utf8Path(p.id));
}

std::vector<SaveSlot> ListSaves(const Profile& p, const fs::path& exe) {
  std::vector<SaveSlot> slots;
  std::error_code ec;
  for (fs::directory_iterator title(UserData(p, exe) / kProfileFolder, ec), end; title != end; title.increment(ec)) {
    if (ec) break;
    if (!title->is_directory(ec)) continue;
    std::error_code ec2;
    for (fs::directory_iterator save(title->path() / "00000001", ec2), end2; save != end2; save.increment(ec2)) {
      if (ec2) break;
      if (!save->is_directory(ec2)) continue;
      SaveSlot s;
      s.folder = save->path();
      const std::u8string u8 = s.folder.filename().u8string();
      s.name.assign(u8.begin(), u8.end());
      s.header = title->path() / "Headers" / "00000001" / WithPathSuffix(s.folder.filename(), ".header");
      s.written = NewestFile(s.folder);
      s.options = s.name.size() >= 7 && s.name.compare(s.name.size() - 7, 7, "OPTIONS") == 0;
      const size_t at = s.name.rfind('_');
      if (at != std::string::npos && at + 1 < s.name.size() &&
          std::all_of(s.name.begin() + at + 1, s.name.end(), [](char c) { return c >= '0' && c <= '9'; })) {
        s.number = std::atoi(s.name.c_str() + at + 1);
      }
      if (s.written) slots.push_back(std::move(s));
    }
  }
  std::sort(slots.begin(), slots.end(), [](const SaveSlot& a, const SaveSlot& b) {
    if (a.options != b.options) return b.options;
    if (a.number != b.number) return a.number < b.number;
    return a.name < b.name;
  });
  return slots;
}

std::vector<SaveCopy> ListCopies(const Profile& p, const Game& game, const fs::path& exe, const SaveSlot& slot) {
  std::vector<SaveCopy> copies;
  std::error_code ec;
  const fs::path title = slot.folder.parent_path().parent_path();
  const fs::path previous =
      UserData(p, exe) / "save-backup" / "previous" /
      PathFromUtf8(std::string(kProfileFolder) + "_" + PathUtf8(title.filename()) + "_00000001_" +
                   PathUtf8(slot.folder.filename()));
  if (fs::is_directory(previous / "package", ec)) {
    copies.push_back({previous, NewestFile(previous / "package"), true, false, false});
  }
  std::vector<SaveCopy> own;
  for (fs::directory_iterator it(BackupsDir(p, game) / slot.folder.filename(), ec), end; it != end; it.increment(ec)) {
    if (ec) break;
    if (!fs::is_directory(it->path() / "package", ec)) continue;
    own.push_back({it->path(), NewestFile(it->path() / "package"), false,
                   fs::exists(it->path() / "before-restore", ec), fs::exists(it->path() / "auto", ec)});
  }
  // Newest first: by the copy's name, its date and time.
  std::sort(own.begin(), own.end(), [](const SaveCopy& a, const SaveCopy& b) { return a.folder > b.folder; });
  copies.insert(copies.end(), own.begin(), own.end());
  return copies;
}

bool BackupSave(const Profile& p, const Game& game, const SaveSlot& slot, const char* mark) {
  std::error_code ec;
  // Two copies of saves with the same name in the same second (the same save name under two title ids,
  // backed up one after the other by an import) get their own folders (code review t18, 2026-11-26).
  fs::path to = BackupsDir(p, game) / slot.folder.filename() / Utf8Path(NowName());
  for (int n = 2; fs::exists(to, ec) && n < 100; ++n) {
    to = BackupsDir(p, game) / slot.folder.filename() / Utf8Path(NowName() + " (" + std::to_string(n) + ")");
  }
  // A copy that fails half way is deleted again: ListCopies would offer its empty package as a copy to put back.
  auto failed = [&](const std::error_code& why, const fs::path& path) {
    Failed(why, path);
    std::error_code ignore;
    fs::remove_all(to, ignore);
    return false;
  };
  if (!CopyTree(slot.folder, to / "package")) {
    const std::string why = g_error;
    std::error_code ignore;
    fs::remove_all(to, ignore);
    g_error = why;
    return false;
  }
  // A header that is there but can't be copied fails the copy: an import deletes the save after it
  // (code review t18: the copy said yes without its header, and the header was gone).
  if (fs::exists(slot.header, ec)) {
    fs::copy_file(slot.header, to / "header", fs::copy_options::overwrite_existing, ec);
    if (ec) return failed(ec, slot.header);
  } else if (ec) {
    return failed(ec, slot.header);
  }
  // The SDK's manifest: the save folder and its header, relative to the user data.
  const std::string save = RelativeSave(slot);
  const fs::path title = slot.folder.parent_path().parent_path();
  const std::string header = std::string(kProfileFolder) + "\\" + PathUtf8(title.filename()) +
                             "\\Headers\\00000001\\" + PathUtf8(slot.folder.filename()) + ".header";
  std::ofstream manifest(to / "manifest.txt", std::ios::binary);
  manifest << save << "\n" << header << "\n";
  if (mark) std::ofstream(to / mark, std::ios::binary) << "1\n";
  return manifest.good();
}

bool RestoreSave(const Profile& p, const Game& game, const SaveSlot& slot, const SaveCopy& copy) {
  std::error_code ec;
  if (!fs::is_directory(copy.folder / "package", ec)) return false;
  if (fs::exists(slot.folder, ec) && !BackupSave(p, game, slot, "before-restore")) return false;
  fs::remove_all(slot.folder, ec);
  if (!CopyTree(copy.folder / "package", slot.folder)) return false;
  if (fs::exists(copy.folder / "header", ec)) {
    fs::create_directories(slot.header.parent_path(), ec);
    fs::copy_file(copy.folder / "header", slot.header, fs::copy_options::overwrite_existing, ec);
  }
  return !ec;
}

int AutoBackup(const Profile& p, const Game& game, const fs::path& exe, size_t keep) {
  int made = 0;
  for (const SaveSlot& slot : ListSaves(p, exe)) {
    auto automatic = [&] {
      std::vector<SaveCopy> autos;
      for (const SaveCopy& c : ListCopies(p, game, exe, slot)) {
        if (c.automatic) autos.push_back(c);  // newest first
      }
      return autos;
    };
    std::vector<SaveCopy> autos = automatic();
    if (!autos.empty() && autos.front().written >= slot.written) continue;  // unchanged since
    if (!BackupSave(p, game, slot, "auto")) continue;
    ++made;
    autos = automatic();
    std::error_code ec;
    for (size_t i = keep; i < autos.size(); ++i) fs::remove_all(autos[i].folder, ec);
  }
  return made;
}

fs::path DailyBackupsDir() { return SkylandersDir() / "Backups" / "Daily"; }

int DailyBackup(size_t keep) {
  // At the launcher's start (its own thread) and before a game starts: one at a time.
  static std::mutex mutex;
  std::lock_guard<std::mutex> lock(mutex);
  const std::time_t now = std::time(nullptr);
  std::tm local{};
#ifdef _WIN32
  localtime_s(&local, &now);
#else
  localtime_r(&now, &local);
#endif
  char day[16];
  std::strftime(day, sizeof(day), "%Y-%m-%d", &local);
  const fs::path root = SkylandersDir(), daily = DailyBackupsDir(), target = daily / day;
  std::error_code ec;
  if (fs::exists(target, ec)) return 0;  // today's is there
  if (!fs::is_directory(root, ec)) return 0;
  // Written under another name first: a copy cut short (the app closed) isn't taken for today's.
  const fs::path stage = daily / (std::string(day) + ".part");
  fs::remove_all(stage, ec);
  int files = 0;
  bool failed = false;
  for (fs::recursive_directory_iterator it(root, ec), end; it != end; it.increment(ec)) {
    if (ec) break;
    const fs::path relative = fs::relative(it->path(), root, ec);
    if (ec) break;
    const std::string first = relative.begin() == relative.end() ? std::string() : PathUtf8(*relative.begin());
    const std::string name = PathUtf8(it->path().filename());
    // Not the copies themselves, the pictures read from the discs (they come back by themselves), or what the
    // games write for themselves (logs, shader caches).
    if (it->is_directory(ec) &&
        ((it.depth() == 0 && (first == "Backups" || first == "Pictures")) || name == "logs" || name == "cache")) {
      it.disable_recursion_pending();
      continue;
    }
    if (!it->is_regular_file(ec)) continue;
    fs::create_directories((stage / relative).parent_path(), ec);
    if (!fs::copy_file(it->path(), stage / relative, fs::copy_options::overwrite_existing, ec)) {
      HubWarn("daily backup: could not copy " + PathUtf8(relative) + ": " + ec.message());
      failed = true;
      break;
    }
    ++files;
  }
  if (failed || !files) {  // nothing to keep yet (a first start)
    fs::remove_all(stage, ec);
    return 0;
  }
  fs::rename(stage, target, ec);
  if (ec) {
    fs::remove_all(stage, ec);
    return 0;
  }
  // The newest `keep` days stay (the names sort by date).
  std::vector<fs::path> days;
  for (fs::directory_iterator it(daily, ec), end; it != end; it.increment(ec)) {
    if (it->is_directory(ec) && it->path().extension() != ".part") days.push_back(it->path());
  }
  std::sort(days.begin(), days.end());
  for (size_t i = 0; i + keep < days.size(); ++i) fs::remove_all(days[i], ec);
  HubLog("daily backup: " + std::to_string(files) + " files in " + PathUtf8(target));
  return files;
}

int DeleteSaves(const Game& game, const fs::path& exe, bool german) {
  int profiles = 0;
  for (const Profile& p : LoadProfiles(german)) {
    bool any = false;
    for (const fs::path& dir : {UserData(p, exe) / kProfileFolder, UserData(p, exe) / "save-backup", BackupsDir(p, game)}) {
      std::error_code ec;
      if (!fs::exists(dir, ec)) continue;
      fs::remove_all(dir, ec);
      any = true;
      if (ec) HubWarn("remove: could not delete " + PathUtf8(dir) + ": " + ec.message());
    }
    if (any) ++profiles;
  }
  HubLog(std::string("removed: the saves of ") + game.key + " (" + std::to_string(profiles) + " profiles)");
  return profiles;
}

}  // namespace coreoflight
