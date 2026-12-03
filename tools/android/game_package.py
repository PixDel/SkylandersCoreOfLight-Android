"""Core of Light for Android: a game's package, <Repo>-<version>-android-arm64.zip.

What the launcher installs into the app's own storage (games.cpp StartGameInstall): the game's libraries from its
Android port's build (android/app/src/main/jniLibs/arm64-v8a, Turnip left out: the launcher brings it once) and
settings_schema.json, the game's settings pages, written by its PC build with --settings_schema (Android can't run a
game on the side to ask it).

    python tools/android/game_package.py --repo GiantsRecomp --version 0.1.0 \
        --libs C:/dev/GiantsRecomp-Android/android/app/src/main/jniLibs/arm64-v8a \
        --pc-exe C:/dev/GiantsRecomp-Android/out/build/win-amd64-release/giantsrecompiled.exe --out dist
"""
import argparse
import os
import subprocess
import sys
import tempfile
import zipfile

LEFT_OUT = {"libvulkan_turnip.so"}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--repo", required=True)
    p.add_argument("--version", required=True)
    p.add_argument("--libs", required=True)
    p.add_argument("--pc-exe", help="the game's PC build, for its settings schema")
    p.add_argument("--out", default="dist")
    a = p.parse_args()

    libs = sorted(f for f in os.listdir(a.libs) if f.endswith(".so") and f not in LEFT_OUT)
    if "libmain.so" not in libs:
        sys.exit(f"no libmain.so in {a.libs}")
    os.makedirs(a.out, exist_ok=True)
    out = os.path.join(a.out, f"{a.repo}-{a.version}-android-arm64.zip")
    with tempfile.TemporaryDirectory() as tmp:
        schema = os.path.join(tmp, "settings_schema.json")
        if a.pc_exe:
            subprocess.run([a.pc_exe, "--settings_schema=" + schema], cwd=tmp, timeout=60,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            if not os.path.isfile(schema):
                print("warning: the PC build wrote no settings schema; the launcher shows no settings pages")
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=6, allowZip64=False) as z:
            for f in libs:
                z.write(os.path.join(a.libs, f), f)
            if os.path.isfile(schema):
                z.write(schema, "settings_schema.json")
            z.writestr("version.txt", a.version + "\n")
    print(f"{out}: {os.path.getsize(out) / 2**20:.0f} MB, {len(libs)} libraries")


if __name__ == "__main__":
    main()
