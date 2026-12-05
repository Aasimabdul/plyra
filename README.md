# Plyra

A dark, minimal media player for Android, Windows and Linux, built on libVLC. Android application ID:
`com.simbuild.plyra`.

Design file: [Plyra — Figma](https://www.figma.com/design/QgmRqrNHAYInG6e2Zqc5AP).
What is in the current version and what has not been tested: [release notes](docs/RELEASE_NOTES.md) and
[feature status](docs/FEATURE_STATUS.md).

## Install

Download from [Releases](https://github.com/Aasimabdul/plyra/releases).

- **Android:** `arm64-v8a` for modern phones, `armeabi-v7a` for older 32-bit phones.
- **Windows:** unzip and run `plyra.exe`. Keep the folder together; it holds Qt, VLC and the VLC plugins.
- **Linux AppImage:** `chmod +x plyra-*.AppImage && ./plyra-*.AppImage`. Qt and VLC are inside. It expects the usual
  desktop libraries from your distribution (glibc 2.39+, X11 or XWayland, OpenGL, fontconfig, FreeType, HarfBuzz,
  FriBidi, ALSA, libgpg-error). Without FUSE, run with `APPIMAGE_EXTRACT_AND_RUN=1`.
- **Debian/Ubuntu:** `sudo apt install ./plyra-*-linux-amd64.deb`.

## Build

### Android

JDK 17, Gradle 8.9, Android SDK 35:

```bash
gradle assembleRelease                  # arm64-v8a and armeabi-v7a
gradle assembleRelease -PplyraAbis=x86_64   # emulator
```

Release signing is read from `PLYRA_KEYSTORE_FILE`, `PLYRA_KEYSTORE_PASSWORD`, `PLYRA_KEY_ALIAS` and
`PLYRA_KEY_PASSWORD`. Without them the APK is debug-signed. In GitHub Actions, set the repository secrets
`PLYRA_KEYSTORE_BASE64` (the keystore, base64-encoded), `PLYRA_KEYSTORE_PASSWORD`, `PLYRA_KEY_ALIAS` and
`PLYRA_KEY_PASSWORD`. Never commit a keystore.

### Linux

```bash
sudo apt install cmake ninja-build g++ qt6-base-dev libvlc-dev libvlccore-dev vlc-plugin-base vlc-plugin-video-output
cmake -S desktop -B build/desktop -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build build/desktop
```

`scripts/package-appimage.sh VERSION` builds the AppImage on Ubuntu 24.04.

### Windows

In an MSYS2 UCRT64 shell with the toolchain, CMake, Ninja, `qt6-base`, `vlc` and `ntldd` installed: build with the
same CMake commands, then run `scripts/package-windows.sh VERSION`.

## Tests

`.github/workflows/ci.yml` builds every package and then runs it:

- Android: `scripts/android-smoke.sh` drives the release build on an Android 14 emulator, including FTP playback.
- Linux: the `.deb` in a clean Ubuntu container and the AppImage in an Arch Linux container.
- Windows: the zip with a clean `PATH`.

Desktop builds have a headless check: `plyra --selftest MEDIA REPORT [SUBTITLE]`.

A release is created from `main` only when all of these pass and the version tag does not exist yet. To release a new
version, raise `versionCode`/`versionName` in `app/build.gradle.kts` and the version in `desktop/CMakeLists.txt`, and
update `docs/RELEASE_NOTES.md`.

## Layout

- `app/` — Android app
- `desktop/` — Qt 6 + libVLC desktop app
- `scripts/` — packaging and tests
- `docs/` — product specification and release notes
- `index.html` — early browser prototype, not part of any release

## Licence

Plyra's own code is MIT licensed. Distributed binaries include third-party software with its own terms, some of it
GPL: see [third-party notices](THIRD_PARTY_NOTICES.md).
