// Core of Light for Android: the launcher's calls into the app's Java side (android/app). See android_jni.h.

#include "android/android_jni.h"

#include <SDL3/SDL.h>
#include <SDL3/SDL_system.h>
#include <android/log.h>
#include <jni.h>

#include <atomic>
#include <cstdlib>
#include <mutex>

namespace coreoflight::android {
namespace fs = std::filesystem;

namespace {

constexpr char kTag[] = "CoreOfLight";

// Global references, taken on SDL's main thread: a thread the launcher starts itself (a download) finds no app class
// with FindClass, as its class loader is the system's.
jclass g_bridge = nullptr;  // de.pixdel.coreoflight.Bridge
jclass g_http = nullptr;    // de.pixdel.coreoflight.Http
fs::path g_files, g_cache, g_shared;

JNIEnv* Env() { return static_cast<JNIEnv*>(SDL_GetAndroidJNIEnv()); }

std::string String(JNIEnv* env, jstring s) {
  if (!s) return {};
  const char* chars = env->GetStringUTFChars(s, nullptr);
  std::string out = chars ? chars : "";
  if (chars) env->ReleaseStringUTFChars(s, chars);
  env->DeleteLocalRef(s);
  return out;
}

bool Clear(JNIEnv* env) {
  if (!env->ExceptionCheck()) return false;
  env->ExceptionDescribe();
  env->ExceptionClear();
  return true;
}

std::string StaticString(const char* method) {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return {};
  jmethodID id = env->GetStaticMethodID(g_bridge, method, "()Ljava/lang/String;");
  if (!id) {
    Clear(env);
    return {};
  }
  jstring s = static_cast<jstring>(env->CallStaticObjectMethod(g_bridge, id));
  if (Clear(env)) return {};
  return String(env, s);
}

jobjectArray Strings(JNIEnv* env, const std::vector<std::string>& list) {
  jclass string_class = env->FindClass("java/lang/String");
  jobjectArray array = env->NewObjectArray(jsize(list.size()), string_class, nullptr);
  for (size_t i = 0; i < list.size(); ++i) {
    jstring s = env->NewStringUTF(list[i].c_str());
    env->SetObjectArrayElement(array, jsize(i), s);
    env->DeleteLocalRef(s);
  }
  env->DeleteLocalRef(string_class);
  return array;
}

}  // namespace

void Init() {
  JNIEnv* env = Env();
  if (!env) return;
  if (!g_bridge) {
    if (jclass c = env->FindClass("de/pixdel/coreoflight/Bridge")) {
      g_bridge = static_cast<jclass>(env->NewGlobalRef(c));
      env->DeleteLocalRef(c);
    }
    if (jclass c = env->FindClass("de/pixdel/coreoflight/Http")) {
      g_http = static_cast<jclass>(env->NewGlobalRef(c));
      env->DeleteLocalRef(c);
    }
    Clear(env);
  }
  g_files = StaticString("filesDir");
  g_cache = StaticString("cacheDir");
  g_shared = StaticString("sharedStorage");
  // The Linux code's folders (platform.cpp, the portal's data_folder.cpp): HOME/Documents/Skylanders is the data
  // folder (the games get <it>/<game> as their user data), the launcher's own settings and the data folder's pointer
  // stay in the app.
  if (!g_shared.empty()) setenv("HOME", g_shared.c_str(), 1);
  if (!g_files.empty()) {
    setenv("XDG_CONFIG_HOME", (g_files / "config").c_str(), 1);
    setenv("XDG_DATA_HOME", (g_files / "data").c_str(), 1);
    setenv("XDG_STATE_HOME", (g_files / "state").c_str(), 1);
  }
  if (!g_cache.empty()) setenv("TMPDIR", g_cache.c_str(), 1);
  if (!g_shared.empty()) setenv("XDG_DOWNLOAD_DIR", (g_shared / "Download").c_str(), 1);
  // Exports and problem reports go to the "desktop" (platform.h DesktopDir); on Android that is the Download folder.
  if (!g_shared.empty()) setenv("XDG_DESKTOP_DIR", (g_shared / "Download").c_str(), 1);
  // The device's language for the launcher's first start (platform.cpp IsGermanOsLocale reads LANG): "de_DE.UTF-8".
  if (std::string tag = StaticString("language"); !tag.empty()) {
    for (char& c : tag) c = c == '-' ? '_' : c;
    setenv("LANG", (tag + ".UTF-8").c_str(), 1);
  }
  __android_log_print(ANDROID_LOG_INFO, kTag, "files %s, shared %s", g_files.c_str(), g_shared.c_str());
}

fs::path FilesDir() { return g_files; }
fs::path CacheDir() { return g_cache; }
fs::path SharedStorage() { return g_shared; }
fs::path SdCard() { return StaticString("sdCard"); }

bool AllFilesAccess() {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return false;
  jmethodID id = env->GetStaticMethodID(g_bridge, "allFilesAccess", "()Z");
  if (!id) return !Clear(env) && false;
  const bool ok = env->CallStaticBooleanMethod(g_bridge, id);
  return !Clear(env) && ok;
}

void BottomVideos(const std::string& key, const fs::path& rom, const std::vector<std::string>& pictures,
                  bool german) {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return;
  jmethodID id = env->GetStaticMethodID(g_bridge, "bottomVideos",
                                        "(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;Z)V");
  if (!id) {
    Clear(env);
    return;
  }
  jstring a = env->NewStringUTF(key.c_str()), b = env->NewStringUTF(rom.string().c_str());
  jobjectArray c = Strings(env, pictures);
  env->CallStaticVoidMethod(g_bridge, id, a, b, c, jboolean(german));
  env->DeleteLocalRef(a);
  env->DeleteLocalRef(b);
  if (c) env->DeleteLocalRef(c);
  Clear(env);
}

void AskAllFilesAccess() {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return;
  if (jmethodID id = env->GetStaticMethodID(g_bridge, "askAllFilesAccess", "()V")) {
    env->CallStaticVoidMethod(g_bridge, id);
  }
  Clear(env);
}

bool HttpGet(const std::string& url, const std::vector<std::string>& headers,
             const std::function<bool(const char*, size_t)>& sink, uint64_t* total) {
  if (total) *total = 0;
  JNIEnv* env = Env();
  if (!env || !g_http) return false;
  jmethodID open = env->GetStaticMethodID(g_http, "open", "(Ljava/lang/String;[Ljava/lang/String;)Lde/pixdel/coreoflight/Http;");
  jmethodID length = env->GetMethodID(g_http, "length", "()J");
  jmethodID read = env->GetMethodID(g_http, "read", "([B)I");
  jmethodID close = env->GetMethodID(g_http, "close", "()V");
  if (!open || !length || !read || !close) {
    Clear(env);
    return false;
  }
  jstring jurl = env->NewStringUTF(url.c_str());
  jobjectArray jheaders = Strings(env, headers);
  jobject http = env->CallStaticObjectMethod(g_http, open, jurl, jheaders);
  env->DeleteLocalRef(jurl);
  env->DeleteLocalRef(jheaders);
  if (Clear(env) || !http) return false;
  if (total) {
    const jlong n = env->CallLongMethod(http, length);
    if (!Clear(env) && n > 0) *total = uint64_t(n);
  }
  bool ok = true;
  jbyteArray buffer = env->NewByteArray(1 << 16);
  std::vector<char> bytes(1 << 16);
  for (;;) {
    const jint got = env->CallIntMethod(http, read, buffer);
    if (Clear(env)) {
      ok = false;
      break;
    }
    if (got < 0) break;
    if (got == 0) continue;
    env->GetByteArrayRegion(buffer, 0, got, reinterpret_cast<jbyte*>(bytes.data()));
    if (!sink(bytes.data(), size_t(got))) {
      ok = false;
      break;
    }
  }
  env->CallVoidMethod(http, close);
  Clear(env);
  env->DeleteLocalRef(buffer);
  env->DeleteLocalRef(http);
  return ok;
}

bool StartGame(const std::string& key, const fs::path& lib_dir, const fs::path& rom, const fs::path& user_data,
               const fs::path& config, const std::vector<std::string>& extra_args, std::string& error) {
  JNIEnv* env = Env();
  if (!env || !g_bridge) {
    error = "no Java bridge";
    return false;
  }
  jmethodID id = env->GetStaticMethodID(
      g_bridge, "startGame",
      "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;)"
      "Ljava/lang/String;");
  if (!id) {
    Clear(env);
    error = "no Bridge.startGame";
    return false;
  }
  jstring a = env->NewStringUTF(key.c_str());
  jstring b = env->NewStringUTF(lib_dir.c_str());
  jstring c = env->NewStringUTF(rom.c_str());
  jstring d = env->NewStringUTF(user_data.c_str());
  jstring e = env->NewStringUTF(config.c_str());
  jobjectArray f = Strings(env, extra_args);
  jstring result = static_cast<jstring>(env->CallStaticObjectMethod(g_bridge, id, a, b, c, d, e, f));
  for (jobject o : {static_cast<jobject>(a), static_cast<jobject>(b), static_cast<jobject>(c),
                    static_cast<jobject>(d), static_cast<jobject>(e), static_cast<jobject>(f)}) {
    env->DeleteLocalRef(o);
  }
  if (Clear(env)) {
    error = "Bridge.startGame failed";
    return false;
  }
  error = String(env, result);  // empty: started
  return error.empty();
}

bool GameRunning() {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return false;
  jmethodID id = env->GetStaticMethodID(g_bridge, "gameRunning", "()Z");
  if (!id) return !Clear(env) && false;
  const bool running = env->CallStaticBooleanMethod(g_bridge, id);
  return !Clear(env) && running;
}

std::string AppVersion() { return StaticString("appVersion"); }

std::string InstallApk(const fs::path& apk) {
  JNIEnv* env = Env();
  if (!env || !g_bridge) return "no Java bridge";
  jmethodID id = env->GetStaticMethodID(g_bridge, "installApk", "(Ljava/lang/String;)Ljava/lang/String;");
  if (!id) {
    Clear(env);
    return "no Bridge.installApk";
  }
  jstring path = env->NewStringUTF(apk.c_str());
  jstring result = static_cast<jstring>(env->CallStaticObjectMethod(g_bridge, id, path));
  env->DeleteLocalRef(path);
  if (Clear(env)) return "Bridge.installApk failed";
  return String(env, result);
}

void OpenUrl(const std::string& url) { SDL_OpenURL(url.c_str()); }

}  // namespace coreoflight::android

// BottomScreen.java: whether the second screen's video plays with its sound.
namespace {
std::atomic<bool> g_video_sound{false};
}

bool coreoflight::android::VideoSoundOn() { return g_video_sound.load(); }

extern "C" JNIEXPORT void JNICALL Java_de_pixdel_coreoflight_Bridge_videoSound(JNIEnv*, jclass, jboolean on) {
  g_video_sound.store(on != JNI_FALSE);
}
