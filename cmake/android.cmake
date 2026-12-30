# Core of Light for Android: the launcher built as the app's libmain.so (SDL3 + OpenGL ES 3 + Dear ImGui), started by
# android/app's CoreOfLightActivity. Included from CMakeLists.txt when ANDROID is set (the NDK's toolchain file).
#
# What differs from the Linux build (docs/android.md):
# - SDL3 is built here from thirdparty/SDL (the release the games' SDK uses, so that one copy of SDL's Java classes in
#   the app serves the launcher and every game);
# - the figure files' AES and MD5 come from the portal's bundled path (android/third_party/aes_128, MIT, and
#   src/android/md5_buffer.c) instead of OpenSSL;
# - downloads go through Java (src/android/android_jni.cpp, HttpURLConnection) instead of CURL, SHA-256 is zarchive's
#   sha_256.c instead of OpenSSL, archives are ZIP only (zip_extract.cpp) instead of libarchive, and there is no
#   libusb (the real portal's reader is left out).

set(COREOFLIGHT_ANDROID_DIR ${CMAKE_CURRENT_SOURCE_DIR}/android)

# SDL3, shared (libSDL3.so next to libmain.so, as SDLActivity loads it).
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST_LIBRARY OFF CACHE BOOL "" FORCE)
set(SDL_TESTS OFF CACHE BOOL "" FORCE)
set(SDL_EXAMPLES OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/thirdparty/SDL SDL EXCLUDE_FROM_ALL)

# libbinkvideo.so: the bottom screen's videos (cmake/ffmpeg_bink.cmake).
include(${CMAKE_CURRENT_LIST_DIR}/ffmpeg_bink.cmake)

# The portal's Alchemy readers (as its CMakeLists builds them without an SDK).
add_library(skylanders_alchemy STATIC
  ${PORTAL_DIR}/src/alchemy/iga_archive.cpp
  ${PORTAL_DIR}/src/alchemy/iga8_archive.cpp
  ${PORTAL_DIR}/src/alchemy/iga11_archive.cpp
  ${PORTAL_DIR}/src/alchemy/igx_reader.cpp
  ${PORTAL_DIR}/src/alchemy/igz_file.cpp
  ${PORTAL_DIR}/src/alchemy/igz6_file.cpp
  ${PORTAL_DIR}/src/alchemy/igz8_file.cpp
  ${PORTAL_DIR}/src/alchemy/inflate.cpp
  ${PORTAL_DIR}/src/alchemy/lzma_decoder.cpp
  ${PORTAL_DIR}/src/alchemy/xenos_dxt.cpp
)
target_include_directories(skylanders_alchemy PUBLIC ${PORTAL_DIR}/src)
target_include_directories(skylanders_alchemy PRIVATE ${SKYLANDERS_STB_DIR})
target_compile_features(skylanders_alchemy PUBLIC cxx_std_23)

# The portal's lang/<language>.txt as bytes, as its CMakeLists.txt builds them into its libraries (src/portal/texts_files.h).
set(portal_lang_bytes "")
set(portal_lang_rows "")
file(GLOB portal_lang_files CONFIGURE_DEPENDS "${PORTAL_DIR}/lang/*.txt")
foreach(file IN LISTS portal_lang_files)
  get_filename_component(name "${file}" NAME_WE)
  file(READ "${file}" hex HEX)
  string(REGEX REPLACE "([0-9a-f][0-9a-f])" "0x\\1," bytes "${hex}")
  string(APPEND portal_lang_bytes "const unsigned char k_${name}[] = {${bytes}};\n")
  string(APPEND portal_lang_rows "    {\"${name}\", k_${name}, sizeof(k_${name})},\n")
  set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${file}")
endforeach()
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/portal_texts_files.cpp.new"
     "#include \"portal/texts_files.h\"\n\nnamespace skylanders::texts {\nnamespace {\n${portal_lang_bytes}}  // namespace\n"
     "extern const BuiltInFile kBuiltInFiles[] = {\n${portal_lang_rows}    {nullptr, nullptr, 0},\n};\n}  // namespace skylanders::texts\n")
configure_file("${CMAKE_CURRENT_BINARY_DIR}/portal_texts_files.cpp.new" "${CMAKE_CURRENT_BINARY_DIR}/portal_texts_files.cpp" COPYONLY)

# The figure files (the list as SKYLANDERS_PORTAL_FIGURE_SOURCES in its CMakeLists), with the bundled AES-128 and MD5 (no SKYLANDERS_PORTAL_CRYPTO_* define).
add_library(skylanders_portal_figures STATIC
  ${PORTAL_DIR}/src/portal/data_folder.cpp
  ${PORTAL_DIR}/src/portal/edited_figures.cpp
  ${PORTAL_DIR}/src/portal/figure_catalog.cpp
  ${PORTAL_DIR}/src/portal/figure_crypto.cpp
  ${PORTAL_DIR}/src/portal/figure_edit.cpp
  ${PORTAL_DIR}/src/portal/figure_file.cpp
  ${PORTAL_DIR}/src/portal/figure_info.cpp
  ${PORTAL_DIR}/src/portal/figure_stats.cpp
  ${PORTAL_DIR}/src/portal/figure_wish.cpp
  ${PORTAL_DIR}/src/portal/figures_folder_use.cpp
  ${PORTAL_DIR}/src/portal/menu_favourites.cpp
  ${PORTAL_DIR}/src/portal/one_copy.cpp
  ${PORTAL_DIR}/src/portal/own_beside_toy.cpp
  ${PORTAL_DIR}/src/portal/save_area.cpp
  ${PORTAL_DIR}/src/portal/shared_files.cpp
  ${PORTAL_DIR}/src/portal/shared_progress.cpp
  ${PORTAL_DIR}/src/portal/soul_gem_cache.cpp
  ${PORTAL_DIR}/src/portal/soul_gem_view.cpp
  ${PORTAL_DIR}/src/portal/trap_villain.cpp
  ${PORTAL_DIR}/src/portal/whole_file.cpp
  ${PORTAL_DIR}/src/portal/texts.cpp
  ${CMAKE_CURRENT_BINARY_DIR}/portal_texts_files.cpp
  ${COREOFLIGHT_ANDROID_DIR}/third_party/aes_128/aes.c
  ${CMAKE_CURRENT_SOURCE_DIR}/src/android/md5_buffer.c
)
target_include_directories(skylanders_portal_figures PUBLIC ${PORTAL_DIR}/src)
target_include_directories(skylanders_portal_figures PRIVATE ${COREOFLIGHT_ANDROID_DIR}/third_party/aes_128)
target_compile_features(skylanders_portal_figures PUBLIC cxx_std_23)

# The launcher itself: libmain.so (SDLActivity's main library).
macro(coreoflight_android_target)
  add_library(coreoflight SHARED
    ${COREOFLIGHT_SOURCES}
    ${IMGUI_DIR}/backends/imgui_impl_sdl3.cpp
    ${IMGUI_DIR}/backends/imgui_impl_opengl3.cpp
    ${CMAKE_CURRENT_BINARY_DIR}/ui_pictures.cpp
    src/android/android_jni.cpp
    ${ZARCHIVE_DIR}/src/sha_256.c
  )
  set_target_properties(coreoflight PROPERTIES OUTPUT_NAME main)
  target_include_directories(coreoflight PRIVATE ${ZARCHIVE_DIR}/src)
  # OpenGL ES 3.0 for ImGui's renderer (imgui_impl_opengl3 with its ES 3 loader, and "#version 300 es").
  target_compile_definitions(coreoflight PRIVATE IMGUI_IMPL_OPENGL_ES3 COREOFLIGHT_ANDROID=1)
endmacro()

macro(coreoflight_android_link)
  target_link_libraries(coreoflight PRIVATE
    skylanders_portal_figures
    skylanders_alchemy
    SDL3::SDL3-shared
    GLESv3
    EGL
    android
    log
  )
  add_dependencies(coreoflight binkvideo)
endmacro()
