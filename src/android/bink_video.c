// The bottom screen's videos: a Bink file (the games' soul gem movies) read frame by frame and decoded with
// FFmpeg's Bink decoder (Bink 2: thirdparty/bink2) into an Android Bitmap (RGBA). Java side: android/app/.../coreoflight/BinkVideo.java.
// The container is read here (as libavformat/bink.c does): the header, the frame index, and per frame the audio
// packets (skipped: the videos play muted) before the video packet.

#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "libavcodec/avcodec.h"
#include "libavutil/imgutils.h"
#include "libavutil/log.h"
#include "libavutil/mem.h"

#define TAG "CoreOfLight"
#ifdef BINK_PROBE
#define LOGW(...) (printf(__VA_ARGS__), printf("\n"))
#else
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#endif

typedef struct Video {
  FILE* file;
  uint32_t tag, frames, width, height, fps_num, fps_den, audio_tracks, next;
  uint32_t* index;  // frames + 1 offsets (the last one: the file's end), the low bit set on key frames
  uint8_t* packet;
  size_t packet_size;
  AVCodecContext* codec;
  AVFrame* frame;
  // The first audio track's sound, decoded while `sound` is on, waiting in `pcm` (16-bit, interleaved) for Java.
  uint32_t audio_rate, audio_flags;
  int sound;
  AVCodecContext* audio;
  AVFrame* audio_frame;
  int16_t* pcm;
  size_t pcm_used, pcm_size;  // in samples (one per channel)
} Video;

#define BINK_AUD_USEDCT 0x1000
#define BINK_AUD_STEREO 0x2000

// FFmpeg's warnings and errors into logcat.
static void Log(void* ptr, int level, const char* fmt, va_list args) {
  (void)ptr;
#ifdef BINK_PROBE
  if (level > AV_LOG_DEBUG) return;
  vprintf(fmt, args);
#else
  if (level > AV_LOG_WARNING) return;
  __android_log_vprint(ANDROID_LOG_WARN, TAG, fmt, args);
#endif
}

static uint32_t Rl32(const uint8_t* p) { return p[0] | p[1] << 8 | p[2] << 16 | (uint32_t)p[3] << 24; }

static int Read32(FILE* f, uint32_t* v) {
  uint8_t b[4];
  if (fread(b, 1, 4, f) != 4) return 0;
  *v = Rl32(b);
  return 1;
}

static void Close(Video* v) {
  if (!v) return;
  if (v->codec) avcodec_free_context(&v->codec);
  if (v->audio) avcodec_free_context(&v->audio);
  if (v->audio_frame) av_frame_free(&v->audio_frame);
  free(v->pcm);
  if (v->frame) av_frame_free(&v->frame);
  if (v->file) fclose(v->file);
  free(v->index);
  free(v->packet);
  free(v);
}

static Video* Open(const char* path) {
  Video* v = calloc(1, sizeof(Video));
  if (!v || !(v->file = fopen(path, "rb"))) {
    LOGW("video %s: cannot open", path);
    Close(v);
    return NULL;
  }
  uint32_t size, largest, unused, flags;
  if (!Read32(v->file, &v->tag) || !Read32(v->file, &size) || !Read32(v->file, &v->frames) ||
      !Read32(v->file, &largest) || !Read32(v->file, &unused) || !Read32(v->file, &v->width) ||
      !Read32(v->file, &v->height) || !Read32(v->file, &v->fps_num) || !Read32(v->file, &v->fps_den) ||
      !Read32(v->file, &flags) || !Read32(v->file, &v->audio_tracks)) {
    Close(v);
    return NULL;
  }
  const uint32_t signature = v->tag & 0xFFFFFF, revision = v->tag >> 24;
  const int bink1 = signature == MKTAG('B', 'I', 'K', 0), bink2 = signature == MKTAG('K', 'B', '2', 0);
  if ((!bink1 && !bink2) || !v->frames || v->frames > 1000000 || !v->fps_num || !v->fps_den || v->audio_tracks > 256 ||
      !v->width || !v->height || v->width > 4096 || v->height > 4096) {
    LOGW("video %s: not a Bink video (%.4s)", path, (const char*)&v->tag);
    Close(v);
    return NULL;
  }
  // A newer field (libavformat/bink.c).
  const int extra = bink1 ? revision == 'k' : revision == 'i' || revision == 'j' || revision == 'k' || revision == 'n';
  if (extra && fseek(v->file, 4, SEEK_CUR)) goto bad;
  // Per audio track: its largest decoded size, then its rate and flags, then its id. The first track's are kept.
  if (fseek(v->file, 4L * v->audio_tracks, SEEK_CUR)) goto bad;
  for (uint32_t t = 0; t < v->audio_tracks; ++t) {
    uint32_t rate_flags;
    if (!Read32(v->file, &rate_flags)) goto bad;
    if (t == 0) {
      v->audio_rate = rate_flags & 0xFFFF;
      v->audio_flags = rate_flags >> 16;
    }
  }
  if (fseek(v->file, 4L * v->audio_tracks, SEEK_CUR)) goto bad;
  v->index = malloc(sizeof(uint32_t) * (v->frames + 1));
  if (!v->index) goto bad;
  for (uint32_t i = 0; i < v->frames; ++i) {
    if (!Read32(v->file, &v->index[i])) goto bad;  // the low bit marks a key frame
  }
  v->index[0] |= 1;  // the first one always is
  v->index[v->frames] = size + 8;
  for (uint32_t i = 0; i < v->frames; ++i) {
    if ((v->index[i + 1] & ~1u) <= (v->index[i] & ~1u)) goto bad;
  }

  // Bink 2: thirdparty/bink2, by its name (FFmpeg 4.4 has no codec id for it).
  const AVCodec* decoder = bink2 ? avcodec_find_decoder_by_name("binkvideo2") : avcodec_find_decoder(AV_CODEC_ID_BINKVIDEO);
  if (!decoder || !(v->codec = avcodec_alloc_context3(decoder)) || !(v->frame = av_frame_alloc())) goto bad;
  v->codec->codec_tag = v->tag;
  v->codec->width = (int)v->width;
  v->codec->height = (int)v->height;
  v->codec->extradata = av_mallocz(4 + AV_INPUT_BUFFER_PADDING_SIZE);
  if (!v->codec->extradata) goto bad;
  v->codec->extradata_size = 4;
  memcpy(v->codec->extradata, &flags, 4);
  if (avcodec_open2(v->codec, decoder, NULL) < 0) goto bad;
  av_log_set_callback(Log);
  return v;
bad:
  LOGW("video %s: unreadable", path);
  Close(v);
  return NULL;
}

static inline uint8_t Clamp(int x) { return x < 0 ? 0 : x > 255 ? 255 : (uint8_t)x; }

// The decoded frame (YUV 4:2:0, BT.601 limited range) into the bitmap's RGBA pixels, scaled to fit by its size.
static void ToRgba(const AVFrame* f, uint8_t* out, uint32_t stride, uint32_t w, uint32_t h) {
  for (uint32_t y = 0; y < h; ++y) {
    const int sy = (int)((uint64_t)y * f->height / h);
    const uint8_t* py = f->data[0] + sy * f->linesize[0];
    const uint8_t* pu = f->data[1] + (sy / 2) * f->linesize[1];
    const uint8_t* pv = f->data[2] + (sy / 2) * f->linesize[2];
    uint8_t* o = out + y * stride;
    for (uint32_t x = 0; x < w; ++x) {
      const int sx = (int)((uint64_t)x * f->width / w);
      const int c = 298 * (py[sx] - 16), d = pu[sx / 2] - 128, e = pv[sx / 2] - 128;
      o[0] = Clamp((c + 409 * e + 128) >> 8);
      o[1] = Clamp((c - 100 * d - 208 * e + 128) >> 8);
      o[2] = Clamp((c + 516 * d + 128) >> 8);
      o[3] = 255;
      o += 4;
    }
  }
}

// The first audio track's packet (with its leading sample count, as libavformat/bink.c hands it on) into v->pcm.
static void DecodeSound(Video* v, const uint8_t* data, uint32_t size) {
  if (!v->audio) {
    const AVCodec* decoder = avcodec_find_decoder(v->audio_flags & BINK_AUD_USEDCT ? AV_CODEC_ID_BINKAUDIO_DCT
                                                                                   : AV_CODEC_ID_BINKAUDIO_RDFT);
    if (!decoder || !v->audio_rate || !(v->audio = avcodec_alloc_context3(decoder)) ||
        !(v->audio_frame = av_frame_alloc())) {
      v->sound = 0;
      return;
    }
    v->audio->sample_rate = (int)v->audio_rate;
    v->audio->channels = v->audio_flags & BINK_AUD_STEREO ? 2 : 1;
    v->audio->codec_tag = v->tag;
    v->audio->extradata = av_mallocz(4 + AV_INPUT_BUFFER_PADDING_SIZE);
    if (v->audio->extradata) {
      v->audio->extradata_size = 4;
      memcpy(v->audio->extradata, &v->tag, 4);
    }
    if (avcodec_open2(v->audio, decoder, NULL) < 0) {
      LOGW("video: its sound can't be decoded");
      avcodec_free_context(&v->audio);
      v->sound = 0;
      return;
    }
  }
  uint8_t* copy = av_malloc(size + AV_INPUT_BUFFER_PADDING_SIZE);
  if (!copy) return;
  memcpy(copy, data, size);
  memset(copy + size, 0, AV_INPUT_BUFFER_PADDING_SIZE);
  AVPacket packet = {0};
  av_init_packet(&packet);
  packet.data = copy;
  packet.size = (int)size;
  const int sent = avcodec_send_packet(v->audio, &packet);
  av_free(copy);
  if (sent < 0) return;
  const int channels = v->audio->channels;
  while (avcodec_receive_frame(v->audio, v->audio_frame) == 0) {
    const AVFrame* f = v->audio_frame;
    const size_t n = (size_t)f->nb_samples;
    if (v->pcm_used + n > v->pcm_size) {
      const size_t want = (v->pcm_used + n) * 2;
      int16_t* bigger = realloc(v->pcm, want * channels * sizeof(int16_t));
      if (!bigger) break;
      v->pcm = bigger;
      v->pcm_size = want;
    }
    int16_t* out = v->pcm + v->pcm_used * channels;
    for (size_t i = 0; i < n; ++i) {
      for (int c = 0; c < channels; ++c) {
        // Planar (the DCT variant) or interleaved (RDFT).
        const float x = f->format == AV_SAMPLE_FMT_FLTP ? ((const float*)f->data[c])[i]
                                                        : ((const float*)f->data[0])[i * channels + c];
        const float y = x * 32767.0f;
        *out++ = (int16_t)(y > 32767.0f ? 32767 : y < -32768.0f ? -32768 : y);
      }
    }
    v->pcm_used += n;
    av_frame_unref(v->audio_frame);
  }
}

// The next frame into v->frame: 1, 0 at the video's end, -1 on an error.
static int Decode(Video* v) {
  while (v->next < v->frames) {
    const uint32_t at = v->index[v->next] & ~1u, size = (v->index[v->next + 1] & ~1u) - at;
    const int key = v->index[v->next] & 1;
    ++v->next;
    if (size > 64u << 20) return -1;
    if (size + AV_INPUT_BUFFER_PADDING_SIZE > v->packet_size) {
      free(v->packet);
      v->packet_size = size + AV_INPUT_BUFFER_PADDING_SIZE;
      if (!(v->packet = malloc(v->packet_size))) return -1;
    }
    if (fseek(v->file, at, SEEK_SET) || fread(v->packet, 1, size, v->file) != size) return -1;
    memset(v->packet + size, 0, AV_INPUT_BUFFER_PADDING_SIZE);
    // The audio packets first, each with its size.
    uint32_t skip = 0;
    for (uint32_t t = 0; t < v->audio_tracks; ++t) {
      if (skip + 4 > size) return -1;
      const uint32_t audio = Rl32(v->packet + skip);
      if (audio > size - skip - 4) return -1;
      if (t == 0 && v->sound && audio >= 4) DecodeSound(v, v->packet + skip + 4, audio);
      skip += 4 + audio;
    }
    AVPacket packet = {0};
    av_init_packet(&packet);
    packet.data = v->packet + skip;
    packet.size = (int)(size - skip);
    if (key) packet.flags |= AV_PKT_FLAG_KEY;  // Bink 2 needs it
    const int sent = avcodec_send_packet(v->codec, &packet);
    if (sent < 0) {
      LOGW("video: frame %u not decoded (%d)", v->next - 1, sent);
      return -1;
    }
    const int got = avcodec_receive_frame(v->codec, v->frame);
    if (got == AVERROR(EAGAIN)) continue;
    if (got < 0) {
      LOGW("video: frame %u not decoded (%d)", v->next - 1, got);
      return -1;
    }
    return 1;
  }
  return 0;
}

#ifdef BINK_PROBE
// binkvideo_probe <file> [frames] [out.ppm]: decodes a video on the device (adb shell) and writes its last frame.
int main(int argc, char** argv) {
  av_log_set_level(AV_LOG_DEBUG);
  Video* v = argc > 1 ? Open(argv[1]) : NULL;
  if (!v) return 1;
  const int frames = argc > 2 ? atoi(argv[2]) : 10;
  printf("%.4s %ux%u, %u frames, %u audio tracks\n", (const char*)&v->tag, v->width, v->height, v->frames,
         v->audio_tracks);
  v->sound = v->audio_tracks > 0;
  int n = 0, r = 0;
  while (n < frames && (r = Decode(v)) > 0) ++n;
  int peak = 0;
  for (size_t i = 0; i < v->pcm_used * (v->audio_flags & BINK_AUD_STEREO ? 2 : 1); ++i) {
    const int x = abs(v->pcm[i]);
    if (x > peak) peak = x;
  }
  printf("decoded %d frames, last result %d; sound %u Hz, flags %x: %zu samples, peak %d\n", n, r, v->audio_rate,
         v->audio_flags, v->pcm_used, peak);
  if (argc > 4) {  // the sound, raw 16-bit
    FILE* raw = fopen(argv[4], "wb");
    if (raw) {
      fwrite(v->pcm, sizeof(int16_t), v->pcm_used * (v->audio_flags & BINK_AUD_STEREO ? 2 : 1), raw);
      fclose(raw);
    }
  }
  if (n && argc > 3) {
    uint8_t* rgba = malloc((size_t)v->width * v->height * 4);
    ToRgba(v->frame, rgba, v->width * 4, v->width, v->height);
    FILE* out = fopen(argv[3], "wb");
    fprintf(out, "P6 %u %u 255\n", v->width, v->height);
    for (size_t i = 0; i < (size_t)v->width * v->height; ++i) fwrite(rgba + i * 4, 1, 3, out);
    fclose(out);
  }
  Close(v);
  return 0;
}
#else
// The next frame into `bitmap`: 1, 0 at the video's end, -1 on an error.
static int Next(JNIEnv* env, Video* v, jobject bitmap) {
  const int got = Decode(v);
  if (got <= 0) return got;
  AndroidBitmapInfo info;
  void* pixels = NULL;
  if (AndroidBitmap_getInfo(env, bitmap, &info) < 0 || info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
      AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) {
    return -1;
  }
  ToRgba(v->frame, pixels, info.stride, info.width, info.height);
  AndroidBitmap_unlockPixels(env, bitmap);
  return 1;
}

JNIEXPORT jlong JNICALL Java_de_pixdel_coreoflight_BinkVideo_open(JNIEnv* env, jclass cls, jstring jpath) {
  (void)cls;
  const char* path = (*env)->GetStringUTFChars(env, jpath, NULL);
  if (!path) return 0;
  Video* v = Open(path);
  (*env)->ReleaseStringUTFChars(env, jpath, path);
  return (jlong)(intptr_t)v;
}

// width, height, and the time per frame in microseconds.
JNIEXPORT void JNICALL Java_de_pixdel_coreoflight_BinkVideo_info(JNIEnv* env, jclass cls, jlong handle, jintArray out) {
  (void)cls;
  const Video* v = (const Video*)(intptr_t)handle;
  if (!v) return;
  const jint values[3] = {(jint)v->width, (jint)v->height, (jint)((uint64_t)v->fps_den * 1000000 / v->fps_num)};
  (*env)->SetIntArrayRegion(env, out, 0, 3, values);
}

JNIEXPORT jint JNICALL Java_de_pixdel_coreoflight_BinkVideo_next(JNIEnv* env, jclass cls, jlong handle, jobject bitmap) {
  (void)cls;
  Video* v = (Video*)(intptr_t)handle;
  return v ? Next(env, v, bitmap) : -1;
}

JNIEXPORT void JNICALL Java_de_pixdel_coreoflight_BinkVideo_close(JNIEnv* env, jclass cls, jlong handle) {
  (void)env;
  (void)cls;
  Close((Video*)(intptr_t)handle);
}

// The first audio track: its rate and channels into out[0..1], a rate of 0 without one.
JNIEXPORT void JNICALL Java_de_pixdel_coreoflight_BinkVideo_audioInfo(JNIEnv* env, jclass cls, jlong handle,
                                                                       jintArray out) {
  (void)cls;
  const Video* v = (const Video*)(intptr_t)handle;
  if (!v) return;
  const jint values[2] = {v->audio_tracks ? (jint)v->audio_rate : 0, v->audio_flags & BINK_AUD_STEREO ? 2 : 1};
  (*env)->SetIntArrayRegion(env, out, 0, 2, values);
}

// Whether the sound is decoded from the next frame on.
JNIEXPORT void JNICALL Java_de_pixdel_coreoflight_BinkVideo_sound(JNIEnv* env, jclass cls, jlong handle, jboolean on) {
  (void)env;
  (void)cls;
  Video* v = (Video*)(intptr_t)handle;
  if (v) v->sound = on && v->audio_tracks;
}

// The sound decoded so far into `out` (16-bit, interleaved): how many values were written; the rest waits.
JNIEXPORT jint JNICALL Java_de_pixdel_coreoflight_BinkVideo_pcm(JNIEnv* env, jclass cls, jlong handle, jshortArray out) {
  (void)cls;
  Video* v = (Video*)(intptr_t)handle;
  if (!v || !v->pcm_used) return 0;
  const int channels = v->audio_flags & BINK_AUD_STEREO ? 2 : 1;
  size_t n = v->pcm_used;
  const size_t room = (size_t)(*env)->GetArrayLength(env, out) / channels;
  if (n > room) n = room;
  (*env)->SetShortArrayRegion(env, out, 0, (jsize)(n * channels), v->pcm);
  memmove(v->pcm, v->pcm + n * channels, (v->pcm_used - n) * channels * sizeof(int16_t));
  v->pcm_used -= n;
  return (jint)(n * channels);
}
#endif
