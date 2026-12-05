# The bottom screen's videos (Android): the games' Bink movies decoded with FFmpeg's Bink decoder (LGPL 2.1+,
# thirdparty/FFmpeg, the 4.4 fork the games' SDK uses). Built as its own libbinkvideo.so (with
# src/android/bink_video.c, its JNI side), so FFmpeg stays a separate, replaceable library. Only libavutil and the
# core of libavcodec with the Bink decoder: cmake/ffmpeg/codec_list.c lists nothing else.

set(FFMPEG_DIR ${CMAKE_CURRENT_SOURCE_DIR}/thirdparty/FFmpeg)
enable_language(ASM)

set(BINKVIDEO_AVUTIL
  ${FFMPEG_DIR}/libavutil/adler32.c
  ${FFMPEG_DIR}/libavutil/aes.c
  ${FFMPEG_DIR}/libavutil/aes_ctr.c
  ${FFMPEG_DIR}/libavutil/audio_fifo.c
  ${FFMPEG_DIR}/libavutil/avstring.c
  ${FFMPEG_DIR}/libavutil/avsscanf.c
  ${FFMPEG_DIR}/libavutil/base64.c
  ${FFMPEG_DIR}/libavutil/blowfish.c
  ${FFMPEG_DIR}/libavutil/bprint.c
  ${FFMPEG_DIR}/libavutil/buffer.c
  ${FFMPEG_DIR}/libavutil/cast5.c
  ${FFMPEG_DIR}/libavutil/camellia.c
  ${FFMPEG_DIR}/libavutil/channel_layout.c
  ${FFMPEG_DIR}/libavutil/color_utils.c
  ${FFMPEG_DIR}/libavutil/cpu.c
  ${FFMPEG_DIR}/libavutil/crc.c
  ${FFMPEG_DIR}/libavutil/des.c
  ${FFMPEG_DIR}/libavutil/dict.c
  ${FFMPEG_DIR}/libavutil/display.c
  ${FFMPEG_DIR}/libavutil/dovi_meta.c
  ${FFMPEG_DIR}/libavutil/downmix_info.c
  ${FFMPEG_DIR}/libavutil/encryption_info.c
  ${FFMPEG_DIR}/libavutil/error.c
  ${FFMPEG_DIR}/libavutil/eval.c
  ${FFMPEG_DIR}/libavutil/fifo.c
  ${FFMPEG_DIR}/libavutil/file.c
  ${FFMPEG_DIR}/libavutil/file_open.c
  ${FFMPEG_DIR}/libavutil/float_dsp.c
  ${FFMPEG_DIR}/libavutil/fixed_dsp.c
  ${FFMPEG_DIR}/libavutil/frame.c
  ${FFMPEG_DIR}/libavutil/hash.c
  ${FFMPEG_DIR}/libavutil/hdr_dynamic_metadata.c
  ${FFMPEG_DIR}/libavutil/hmac.c
  ${FFMPEG_DIR}/libavutil/hwcontext.c
  ${FFMPEG_DIR}/libavutil/imgutils.c
  ${FFMPEG_DIR}/libavutil/integer.c
  ${FFMPEG_DIR}/libavutil/intmath.c
  ${FFMPEG_DIR}/libavutil/lfg.c
  ${FFMPEG_DIR}/libavutil/lls.c
  ${FFMPEG_DIR}/libavutil/log.c
  ${FFMPEG_DIR}/libavutil/log2_tab.c
  ${FFMPEG_DIR}/libavutil/mathematics.c
  ${FFMPEG_DIR}/libavutil/mastering_display_metadata.c
  ${FFMPEG_DIR}/libavutil/md5.c
  ${FFMPEG_DIR}/libavutil/mem.c
  ${FFMPEG_DIR}/libavutil/murmur3.c
  ${FFMPEG_DIR}/libavutil/opt.c
  ${FFMPEG_DIR}/libavutil/parseutils.c
  ${FFMPEG_DIR}/libavutil/pixdesc.c
  ${FFMPEG_DIR}/libavutil/pixelutils.c
  ${FFMPEG_DIR}/libavutil/random_seed.c
  ${FFMPEG_DIR}/libavutil/rational.c
  ${FFMPEG_DIR}/libavutil/reverse.c
  ${FFMPEG_DIR}/libavutil/rc4.c
  ${FFMPEG_DIR}/libavutil/ripemd.c
  ${FFMPEG_DIR}/libavutil/samplefmt.c
  ${FFMPEG_DIR}/libavutil/sha.c
  ${FFMPEG_DIR}/libavutil/sha512.c
  ${FFMPEG_DIR}/libavutil/slicethread.c
  ${FFMPEG_DIR}/libavutil/spherical.c
  ${FFMPEG_DIR}/libavutil/stereo3d.c
  ${FFMPEG_DIR}/libavutil/threadmessage.c
  ${FFMPEG_DIR}/libavutil/time.c
  ${FFMPEG_DIR}/libavutil/timecode.c
  ${FFMPEG_DIR}/libavutil/tree.c
  ${FFMPEG_DIR}/libavutil/twofish.c
  ${FFMPEG_DIR}/libavutil/utils.c
  ${FFMPEG_DIR}/libavutil/xga_font_data.c
  ${FFMPEG_DIR}/libavutil/xtea.c
  ${FFMPEG_DIR}/libavutil/tea.c
  ${FFMPEG_DIR}/libavutil/tx.c
  ${FFMPEG_DIR}/libavutil/aarch64/cpu.c
)

set(BINKVIDEO_AVCODEC
  ${FFMPEG_DIR}/libavcodec/allcodecs.c
  ${FFMPEG_DIR}/libavcodec/avcodec.c
  ${FFMPEG_DIR}/libavcodec/avpacket.c
  ${FFMPEG_DIR}/libavcodec/bitstream.c
  ${FFMPEG_DIR}/libavcodec/codec_desc.c
  ${FFMPEG_DIR}/libavcodec/codec_par.c
  ${FFMPEG_DIR}/libavcodec/decode.c
  ${FFMPEG_DIR}/libavcodec/encode.c
  ${FFMPEG_DIR}/libavcodec/bsf.c
  ${FFMPEG_DIR}/libavcodec/bitstream_filters.c
  ${FFMPEG_DIR}/libavcodec/null_bsf.c
  ${FFMPEG_DIR}/libavcodec/imgconvert.c
  ${FFMPEG_DIR}/libavcodec/mathtables.c
  ${FFMPEG_DIR}/libavcodec/options.c
  ${FFMPEG_DIR}/libavcodec/profiles.c
  ${FFMPEG_DIR}/libavcodec/utils.c
  ${FFMPEG_DIR}/libavcodec/pthread.c
  ${FFMPEG_DIR}/libavcodec/pthread_slice.c
  ${FFMPEG_DIR}/libavcodec/pthread_frame.c
  ${FFMPEG_DIR}/libavcodec/bink.c
  ${FFMPEG_DIR}/libavcodec/binkdsp.c
  ${FFMPEG_DIR}/libavcodec/blockdsp.c
  ${FFMPEG_DIR}/libavcodec/hpeldsp.c
  ${FFMPEG_DIR}/libavcodec/aarch64/hpeldsp_init_aarch64.c
  ${FFMPEG_DIR}/libavcodec/aarch64/hpeldsp_neon.S
  # The videos' sound (a two-finger tap on the screen): Bink audio, through cmake/ffmpeg/binkaudio.c.
  ${CMAKE_CURRENT_SOURCE_DIR}/cmake/ffmpeg/binkaudio.c
  ${FFMPEG_DIR}/libavcodec/dct.c
  ${FFMPEG_DIR}/libavcodec/dct32_float.c
  ${FFMPEG_DIR}/libavcodec/rdft.c
  ${FFMPEG_DIR}/libavcodec/fft_float.c
  ${FFMPEG_DIR}/libavcodec/fft_init_table.c
  ${FFMPEG_DIR}/libavcodec/mdct_float.c
  ${FFMPEG_DIR}/libavcodec/wma_freqs.c
  ${FFMPEG_DIR}/libavcodec/aarch64/fft_init_aarch64.c
  ${FFMPEG_DIR}/libavcodec/aarch64/fft_neon.S
  ${FFMPEG_DIR}/libavcodec/aarch64/mdct_neon.S
  # Bink 2 (Giants, Swap Force, Trap Team): the unmerged ffmpeg-devel decoder, thirdparty/bink2/README.md.
  ${CMAKE_CURRENT_SOURCE_DIR}/thirdparty/bink2/bink2.c
)

add_library(binkvideo SHARED ${BINKVIDEO_AVUTIL} ${BINKVIDEO_AVCODEC} ${CMAKE_CURRENT_SOURCE_DIR}/src/android/bink_video.c)
# libavcodec/codec_list.c and bsf_list.c from cmake/ffmpeg instead of FFmpeg's configure.
target_include_directories(binkvideo BEFORE PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/cmake/ffmpeg)
target_include_directories(binkvideo PRIVATE ${FFMPEG_DIR} ${FFMPEG_DIR}/compat/atomics/gcc)
# bink2.c includes libavcodec's headers by their bare names (only it: libavcodec/jni.h would hide <jni.h>).
set_source_files_properties(${CMAKE_CURRENT_SOURCE_DIR}/thirdparty/bink2/bink2.c PROPERTIES
                            INCLUDE_DIRECTORIES ${FFMPEG_DIR}/libavcodec)
target_compile_definitions(binkvideo PRIVATE HAVE_AV_CONFIG_H _USE_MATH_DEFINES)
target_compile_options(binkvideo PRIVATE -w -O2)
target_link_libraries(binkvideo PRIVATE jnigraphics log m)
target_link_options(binkvideo PRIVATE -Wl,--no-undefined)
# Hidden visibility: the NEON .S files address their tables PC-relative, which a shared object only allows against
# local symbols (as in the SDK). The JNI functions are exported by their JNIEXPORT.
set_target_properties(binkvideo PROPERTIES C_VISIBILITY_PRESET hidden)

# binkvideo_probe (built only when asked for): decodes a video on the device from adb shell, for debugging.
add_executable(binkvideo_probe EXCLUDE_FROM_ALL ${BINKVIDEO_AVUTIL} ${BINKVIDEO_AVCODEC}
               ${CMAKE_CURRENT_SOURCE_DIR}/src/android/bink_video.c)
target_include_directories(binkvideo_probe BEFORE PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/cmake/ffmpeg)
target_include_directories(binkvideo_probe PRIVATE ${FFMPEG_DIR} ${FFMPEG_DIR}/compat/atomics/gcc)
target_compile_definitions(binkvideo_probe PRIVATE HAVE_AV_CONFIG_H _USE_MATH_DEFINES BINK_PROBE)
target_compile_options(binkvideo_probe PRIVATE -w -O2)
target_link_libraries(binkvideo_probe PRIVATE log m)
