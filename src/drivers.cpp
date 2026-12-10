#include "drivers.h"

#include <cctype>
#include <fstream>
#include <regex>
#include <sstream>

#include "game_settings.h"
#include "hub_log.h"
#include "platform.h"
#include "zip_extract.h"
#ifdef __ANDROID__
#include <android/api-level.h>
#include <dlfcn.h>
#include <sys/system_properties.h>

#include "android/android_jni.h"
#include <SDL3/SDL_system.h>
#endif

namespace coreoflight {
namespace {

namespace fs = std::filesystem;

constexpr const char* kNameFile = "driver.txt";        // the driver's name, beside its .so
constexpr const char* kFailedFile = "load_failed.txt";  // a game's note that it didn't load (rexglue)

bool IsElf(const fs::path& file) {
  std::ifstream in(file, std::ios::binary);
  char magic[4] = {};
  in.read(magic, 4);
  return in.gcount() == 4 && magic[0] == 0x7f && magic[1] == 'E' && magic[2] == 'L' && magic[3] == 'F';
}

std::string ReadText(const fs::path& file) {
  std::ifstream in(file, std::ios::binary);
  std::stringstream ss;
  ss << in.rdbuf();
  return ss.str();
}

// A string field of meta.json ("libraryName", "name"), without a JSON parser: the files are small and flat.
std::string MetaField(const std::string& meta, const std::string& key) {
  const std::regex re("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"");
  std::smatch m;
  return std::regex_search(meta, m, re) ? m[1].str() : std::string();
}

// Whether this device's system has every function the driver calls from Android's C library (libc, libm, libdl).
// Mr. Purple's newer builds say minApi 30 but call functions of newer Androids (T29: pthread_getaffinity_np, not on
// Android 13), and a game whose driver doesn't load falls back to the system driver, which draws the 3D scene wrong.
// Loading it here to see isn't possible (it needs libhardware.so, which the game gets through adrenotools in the
// vendor's namespace and the launcher's process doesn't), so its ELF's versioned imports are looked up one by one.
bool CallsOnlyWhatIsHere(const fs::path& so, std::string& error) {
#ifdef __ANDROID__
  const std::string elf = ReadText(so);
  auto u16 = [&](size_t at) { return at + 2 <= elf.size() ? uint16_t(uint8_t(elf[at]) | uint8_t(elf[at + 1]) << 8) : uint16_t(0); };
  auto u32 = [&](size_t at) { return at + 4 <= elf.size() ? uint32_t(u16(at)) | uint32_t(u16(at + 2)) << 16 : 0u; };
  auto u64 = [&](size_t at) { return uint64_t(u32(at)) | uint64_t(u32(at + 4)) << 32; };
  auto str = [&](size_t at) {
    std::string out;
    while (at < elf.size() && elf[at]) out += elf[at++];
    return out;
  };
  if (elf.size() < 64 || elf[4] != 2) return true;  // not a 64-bit ELF: the game will say
  const uint64_t shoff = u64(0x28);
  const uint16_t shentsize = u16(0x3a), shnum = u16(0x3c);
  struct Section { uint32_t type, link; uint64_t offset, size, entsize; };
  std::vector<Section> sections;
  for (uint16_t i = 0; i < shnum; ++i) {
    const size_t at = size_t(shoff) + size_t(i) * shentsize;
    sections.push_back({u32(at + 4), u32(at + 40), u64(at + 24), u64(at + 32), u64(at + 56)});
  }
  const Section* dynsym = nullptr;
  const Section* versym = nullptr;
  const Section* verneed = nullptr;
  for (const Section& sec : sections) {
    if (sec.type == 11) dynsym = &sec;              // SHT_DYNSYM
    if (sec.type == 0x6fffffff) versym = &sec;      // SHT_GNU_versym
    if (sec.type == 0x6ffffffe) verneed = &sec;     // SHT_GNU_verneed
  }
  if (!dynsym || !versym || !verneed || dynsym->link >= sections.size()) return true;
  const uint64_t strtab = sections[dynsym->link].offset;
  // Version index -> (library, version) of the needed libraries.
  std::vector<std::pair<std::string, std::string>> versions(0x8000);
  for (size_t at = verneed->offset, n = 0; n < 64; ++n) {
    const std::string file = str(strtab + u32(at + 4));
    for (size_t aux = at + u32(at + 8), k = 0; k < u16(at + 2); ++k) {
      versions[u16(aux + 6) & 0x7fff] = {file, str(strtab + u32(aux + 8))};
      if (!u32(aux + 12)) break;
      aux += u32(aux + 12);
    }
    if (!u32(at + 12)) break;
    at += u32(at + 12);
  }
  const uint64_t count = dynsym->entsize ? dynsym->size / dynsym->entsize : 0;
  for (uint64_t i = 1; i < count; ++i) {
    const size_t at = size_t(dynsym->offset + i * 24);
    const uint8_t info = uint8_t(elf[at + 4]);
    if (u16(at + 6) != 0 || (info >> 4) == 2) continue;  // defined here, or weak: fine without it
    const auto& [file, version] = versions[u16(size_t(versym->offset + i * 2)) & 0x7fff];
    if (file != "libc.so" && file != "libm.so" && file != "libdl.so") continue;
    const std::string name = str(strtab + u32(at));
    if (!name.empty() && !dlvsym(RTLD_DEFAULT, name.c_str(), version.c_str())) {
      HubLog("driver: " + name + "@" + version + " (" + file + ") is missing on this device");
      error = "it needs a newer Android than this device has (" + name + ")";
      return false;
    }
  }
#else
  (void)so;
  (void)error;
#endif
  return true;
}

}  // namespace

fs::path DriversDir() {
#ifdef __ANDROID__
  return android::FilesDir() / "drivers";
#else
  return {};
#endif
}

std::string DriverLoadFailure() {
  const fs::path dir = DriversDir();
  if (dir.empty()) return {};
  std::string text = ReadText(dir / kFailedFile);
  // "<name>\n<why>\n": the why.
  const size_t line = text.find('\n');
  if (line != std::string::npos) text = text.substr(line + 1);
  while (!text.empty() && (text.back() == '\n' || text.back() == '\r' || text.back() == ' ')) text.pop_back();
  if (text.empty() && fs::exists(dir / kFailedFile)) text = "?";
  return text;
}

bool DriverPossibleHere() {
#ifdef __ANDROID__
  // As SSAActivity.isAdreno: the SoC's maker, else the board's names.
  auto prop = [](const char* key) {
    char value[PROP_VALUE_MAX] = "";
    __system_property_get(key, value);
    std::string s = value;
    for (char& c : s) c = char(std::tolower(static_cast<unsigned char>(c)));
    return s;
  };
  if (android_get_device_api_level() < 30) return false;
  const std::string soc = prop("ro.soc.manufacturer");
  if (soc == "qti" || soc.find("qualcomm") != std::string::npos) return true;
  const std::string hw = prop("ro.hardware") + " " + prop("ro.product.board") + " " + prop("ro.board.platform");
  return std::regex_search(hw, std::regex("qcom|qualcomm|sm[0-9]|kalama|pineapple|sun|taro|lahaina"));
#else
  return false;
#endif
}

bool DriverChoiceMade() {
  const fs::path dir = DriversDir();
  std::error_code ec;
  return !dir.empty() && fs::exists(fs::path(dir).concat(".chosen"), ec);
}

void MarkDriverChoiceMade() {
  const fs::path dir = DriversDir();
  if (!dir.empty()) std::ofstream(fs::path(dir).concat(".chosen")) << "1\n";
}

std::string InstalledDriverName() {
  const fs::path dir = DriversDir();
  std::error_code ec;
  if (dir.empty() || !fs::is_directory(dir, ec)) return {};
  std::string so;
  for (fs::directory_iterator it(dir, ec), end; !ec && it != end; it.increment(ec)) {
    if (it->path().extension() == ".so") so = PathUtf8(it->path().filename());
  }
  if (so.empty()) return {};
  std::string name = ReadText(dir / kNameFile);
  while (!name.empty() && (name.back() == '\n' || name.back() == '\r' || name.back() == ' ')) name.pop_back();
  return name.empty() ? so : name;
}

bool InstallDriver(const fs::path& file, const std::string& name, std::string& error) {
  const fs::path dir = DriversDir();
  if (dir.empty()) {
    error = "no drivers folder on this platform";
    return false;
  }
  const fs::path stage = fs::path(dir).concat(".new"), unpack = fs::path(dir).concat(".unpack"),
                 old = fs::path(dir).concat(".old");
  std::error_code ec;
  fs::remove_all(stage, ec);
  fs::remove_all(unpack, ec);
  fs::remove_all(old, ec);
  fs::create_directories(stage, ec);
  fs::path so;
  std::string shown = name;
  if (IsElf(file)) {
    so = file;
  } else {
    if (!ExtractZip(file, unpack, nullptr, error)) {
      fs::remove_all(stage, ec);
      fs::remove_all(unpack, ec);
      error = "not a driver: " + error;
      return false;
    }
    // meta.json names the library when the zip has several; any folder depth.
    std::string wanted;
    std::vector<fs::path> libs;
    for (fs::recursive_directory_iterator it(unpack, ec), end; !ec && it != end; it.increment(ec)) {
      if (!it->is_regular_file(ec)) continue;
      const fs::path& p = it->path();
      if (p.filename() == "meta.json") {
        const std::string meta = ReadText(p);
        wanted = MetaField(meta, "libraryName");
        if (shown.empty()) shown = MetaField(meta, "name");
      } else if (p.extension() == ".so" && IsElf(p)) {
        libs.push_back(p);
      }
    }
    for (const fs::path& p : libs) {
      if (!wanted.empty() && PathUtf8(p.filename()) == wanted) so = p;
    }
    if (so.empty() && libs.size() == 1) so = libs.front();
    if (so.empty()) {
      fs::remove_all(stage, ec);
      fs::remove_all(unpack, ec);
      error = libs.empty() ? "the file has no driver library (.so) in it" : "the file has several libraries and no meta.json naming one";
      return false;
    }
  }
  if (shown.empty()) shown = PathUtf8(file.stem());
  fs::copy_file(so, stage / so.filename(), fs::copy_options::overwrite_existing, ec);
  if (!ec && !CallsOnlyWhatIsHere(stage / so.filename(), error)) {
    fs::remove_all(stage, ec);
    fs::remove_all(unpack, ec);
    return false;
  }
  if (!ec) std::ofstream(stage / kNameFile) << shown << "\n";
  fs::remove_all(unpack, ec);
  if (ec) {
    fs::remove_all(stage, ec);
    error = "the driver couldn't be copied";
    return false;
  }
  // The old one aside first, so a failed rename leaves one of them in place.
  if (fs::exists(dir, ec)) fs::rename(dir, old, ec);
  fs::rename(stage, dir, ec);
  if (ec) {
    fs::rename(old, dir, ec);
    fs::remove_all(stage, ec);
    error = "the driver couldn't be put in place";
    return false;
  }
  fs::remove_all(old, ec);
  HubLog("driver: " + shown + " installed (" + PathUtf8(so.filename()) + ")");
  return true;
}

void RemoveDriver() {
  const fs::path dir = DriversDir();
  if (dir.empty()) return;
  std::error_code ec;
  fs::remove_all(dir, ec);
  HubLog("driver: removed, the games use the system's");
}

int SetGamesDriverChoice(const std::vector<fs::path>& tomls, bool custom) {
  int written = 0;
  for (const fs::path& toml : tomls) {
    // The game's own category for it (rexglue vulkan_instance.cpp); the TOML's headers are only grouping.
    if (WriteGameSetting(toml, "UI/Vulkan", "vulkan_driver_choice", "string", custom ? "custom" : "system")) {
      ++written;
    } else {
      HubWarn("driver: could not write vulkan_driver_choice into " + PathUtf8(toml));
    }
  }
  return written;
}

fs::path LosslessDllPath() {
#ifdef __ANDROID__
  // The folder SDL gives the games (lsfg_framegen.cpp DllPath): the same app, so the same folder.
  const char* dir = SDL_GetAndroidExternalStoragePath();
  if (dir && *dir) return fs::path(dir) / "Lossless.dll";
#endif
  return {};
}

bool InstallLosslessDll(const fs::path& file, std::string& error) {
  const fs::path target = LosslessDllPath();
  if (target.empty()) {
    error = "not here";
    return false;
  }
  std::error_code ec;
  const uintmax_t size = fs::file_size(file, ec);
  char magic[2] = {};
  {
    std::ifstream in(file, std::ios::binary);
    in.read(magic, 2);
  }
  if (ec || size < 1024 * 1024 || magic[0] != 'M' || magic[1] != 'Z') {
    error = "not Lossless Scaling's Lossless.dll";
    return false;
  }
  fs::create_directories(target.parent_path(), ec);
  const fs::path part = target.parent_path() / "Lossless.dll.part";
  fs::copy_file(file, part, fs::copy_options::overwrite_existing, ec);
  if (!ec) fs::rename(part, target, ec);
  if (ec) {
    fs::remove(part, ec);
    error = "could not copy it (" + ec.message() + ")";
    return false;
  }
  HubLog("frame generation: Lossless.dll put in (" + std::to_string(size) + " bytes)");
  return true;
}

}  // namespace coreoflight
