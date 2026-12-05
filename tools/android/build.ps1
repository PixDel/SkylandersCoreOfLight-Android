<#
.SYNOPSIS
Core of Light for Android: builds the launcher's native side (out/build/android-arm64: libmain.so and libSDL3.so) with
the NDK, copies it with libc++_shared.so and the Turnip driver the games use into android/app/src/main/jniLibs, the
fonts and the license notices (tsapZ's MIT license and the third-party ones) into the app's assets, and runs
Gradle's assembleDebug (assembleRelease with -Release). -Package also writes the release asset the app's own update
looks for, dist/CoreOfLight-<versionName>-android-arm64.apk (an update installs only when it is signed with the same
key as the installed app).

.USAGE
    tools\android\build.ps1 [-Ndk <path>] [-Release] [-Install] [-Package]
#>
param(
    [string]$Ndk = "$env:USERPROFILE\Android\sdk\ndk\30.0.16248370",
    [string]$Sdk = "$env:USERPROFILE\Android\sdk",
    [string]$Gradle = "$env:USERPROFILE\Android\gradle-8.9\bin\gradle.bat",
    [string]$JavaHome = "",
    [string]$Driver = "C:\dev\tools\turnip\T30\vulkan.purple.so",
    [switch]$Release,
    [switch]$Install,
    [switch]$Package
)
$ErrorActionPreference = "Stop"
$Root = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
$BuildDir = Join-Path $Root "out\build\android-arm64"
$JniDir = Join-Path $Root "android\app\src\main\jniLibs\arm64-v8a"
$Assets = Join-Path $Root "android\app\src\main\assets"

# The native side.
$vs = "C:\Program Files\Microsoft Visual Studio\2022\Community\Common7\IDE\CommonExtensions\Microsoft\CMake"
if (Test-Path $vs) { $env:PATH = "$vs\CMake\bin;$vs\Ninja;$env:PATH" }
if (-not (Test-Path (Join-Path $BuildDir "build.ninja"))) {
    & cmake -S $Root -B $BuildDir -G Ninja "-DCMAKE_TOOLCHAIN_FILE=$Ndk/build/cmake/android.toolchain.cmake" `
        -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release `
        -DBUILD_TESTING=OFF
    if ($LASTEXITCODE -ne 0) { throw "cmake configure failed" }
}
& cmake --build $BuildDir --target coreoflight
if ($LASTEXITCODE -ne 0) { throw "native build failed" }

New-Item -ItemType Directory -Force $JniDir | Out-Null
Get-ChildItem $JniDir -Filter *.so | Remove-Item -Force
Copy-Item (Join-Path $BuildDir "libmain.so") $JniDir -Force
Copy-Item (Join-Path $BuildDir "libbinkvideo.so") $JniDir -Force
Copy-Item (Join-Path $BuildDir "SDL\libSDL3.so") $JniDir -Force
Copy-Item (Join-Path $Ndk "toolchains\llvm\prebuilt\windows-x86_64\sysroot\usr\lib\aarch64-linux-android\libc++_shared.so") $JniDir -Force
# Mesa Turnip (MIT) for the games on Adreno GPUs: once in the app, not in every game package.
if (Test-Path $Driver) { Copy-Item $Driver (Join-Path $JniDir "libvulkan_turnip.so") -Force }
else { Write-Warning "Turnip driver not found ($Driver): the games use the system driver" }
New-Item -ItemType Directory -Force (Join-Path $Assets "fonts") | Out-Null
Copy-Item (Join-Path $Root "fonts\*") (Join-Path $Assets "fonts") -Force
# The notices of everything in the APK: Core of Light's MIT license (tsapZ) and the code built into it.
$Licenses = Join-Path $Assets "licenses"
New-Item -ItemType Directory -Force $Licenses | Out-Null
Copy-Item (Join-Path $Root "LICENSE") (Join-Path $Licenses "CoreOfLight.txt") -Force
Copy-Item (Join-Path $Root "thirdparty\SDL\LICENSE.txt") (Join-Path $Licenses "SDL3.txt") -Force
Copy-Item (Join-Path $Root "thirdparty\imgui\LICENSE.txt") (Join-Path $Licenses "imgui.txt") -Force
Copy-Item (Join-Path $Root "thirdparty\zstd\LICENSE") (Join-Path $Licenses "zstd.txt") -Force
Copy-Item (Join-Path $Root "thirdparty\zarchive\LICENSE") (Join-Path $Licenses "zarchive.txt") -Force
Copy-Item (Join-Path $Root "thirdparty\skylanders-portal\LICENSE") (Join-Path $Licenses "skylanders-portal.txt") -Force
Copy-Item (Join-Path $Root "fonts\OFL.txt") (Join-Path $Licenses "fonts-OFL.txt") -Force
# libbinkvideo.so: FFmpeg's libavutil and libavcodec (LGPL 2.1+) with the Bink 2 decoder (thirdparty/bink2).
Copy-Item (Join-Path $Root "thirdparty\FFmpeg\COPYING.LGPLv2.1") (Join-Path $Licenses "FFmpeg-LGPL-2.1.txt") -Force
"libbinkvideo.so: FFmpeg 4.4 (https://ffmpeg.org, source: https://github.com/wmarti/FFmpeg) with Paul B Mahol's Bink 2 decoder (ffmpeg-devel, 2022-06-01), LGPL 2.1 or later; see FFmpeg-LGPL-2.1.txt" |
    Set-Content -Encoding ascii (Join-Path $Licenses "FFmpeg.txt")
"Mesa Turnip (libvulkan_turnip.so): MIT license, https://docs.mesa3d.org/license.html" |
    Set-Content -Encoding ascii (Join-Path $Licenses "turnip.txt")

if (-not $JavaHome) {
    $JavaHome = (Get-ChildItem "$env:USERPROFILE\Android" -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue | Select-Object -First 1).FullName
    if (-not $JavaHome) { $JavaHome = (Get-ChildItem 'C:\Program Files\Microsoft' -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName }
}
$env:JAVA_HOME = $JavaHome
if (-not (Test-Path (Join-Path $Root "android\local.properties"))) {
    "sdk.dir=$($Sdk -replace '\','/')" | Set-Content -Encoding ascii (Join-Path $Root "android\local.properties")
}
Push-Location (Join-Path $Root "android")
try {
    $ErrorActionPreference = "Continue"
    $task = if ($Release) { "assembleRelease" } else { "assembleDebug" }
    & $Gradle --quiet --no-daemon $task 2>&1 | ForEach-Object { "$_" }
    $code = $LASTEXITCODE
    $ErrorActionPreference = "Stop"
    if ($code -ne 0) { throw "gradle failed" }
} finally { Pop-Location }
$apk = if ($Release) { Join-Path $Root "android\app\build\outputs\apk\release\app-release.apk" }
       else { Join-Path $Root "android\app\build\outputs\apk\debug\app-debug.apk" }
"APK: $apk ({0:N0} MB)" -f ((Get-Item $apk).Length / 1MB)
if ($Package) {
    $gradleFile = Get-Content (Join-Path $Root "android\app\build.gradle") -Raw
    if ($gradleFile -notmatch 'versionName\s+"([^"]+)"') { throw "no versionName in android/app/build.gradle" }
    $dist = Join-Path $Root "dist"
    New-Item -ItemType Directory -Force $dist | Out-Null
    $asset = Join-Path $dist ("CoreOfLight-" + $Matches[1] + "-android-arm64.apk")
    Copy-Item $apk $asset -Force
    "Release asset: $asset"
}
if ($Install) { & "C:\platform-tools\adb.exe" install -r $apk }
