# Plyra Player

**Every Frame. Every Format.** Minimal dark-navy/cyan media player. Android application ID: `com.simbuild.plyra`.

## UI design

The editable Figma file contains Android Home and Video Player screens: [Plyra Player — Mobile UI](https://www.figma.com/design/QgmRqrNHAYInG6e2Zqc5AP).

### Android native app
- Home screen with Open video, Browse files, direct network URL, Web, Settings and a resume-last-playback card.
- Recent/last-played entry and resume position stored locally in app preferences.
- Native libVLC playback and Android document picker.
- Play/pause, seek bar, ±10-second seek and 0.5×–2× speed.
- Embedded audio-track and subtitle-track selection.
- External audio and subtitle file pickers (attachment support depends on media/engine behaviour).
- Direct URL playback entry for supported HTTP(S), RTSP, FTP and SMB media URLs.
- Swipe seeking, volume and brightness gestures.
- In-app WebView with address/search bar.
- Dark navy surfaces, cyan accent and compact playback controls.

### Linux desktop starter
- Qt 6 + libVLC native player in `desktop/`.
- Open local files or direct network media URLs.
- Play/pause, seeking, speed control, embedded audio/subtitle selection and external audio/subtitle attachment.
- Web search opens the system browser.
- A GitHub Actions workflow builds and uploads a Linux x86-64 archive; this is a runtime-dependent archive, not a self-contained installer.

## Not complete yet

This is an active implementation, not a finished VLC replacement. The Android build is being checked by GitHub Actions; device playback and UI still need testing on real hardware. The following requested features remain incomplete:
- Full local media library scan, folder browsing and library sorting.
- FTP/SMB directory browsing and secure saved server profiles (currently direct media URL entry only).
- UPnP/DLNA discovery, browsing and renderer casting.
- Chromecast support.
- Subtitle provider integration for searching and downloading subtitle files (current search opens a provider website).
- Full Windows desktop build and installer.
- Robust subtitle/audio delay controls, background playback, exhaustive codec/device tests and signed releases.

## Format support and 4K

The native libVLC engine targets formats including MKV, MP4, MOV, AVI, H.264/AVC and H.265/HEVC. Actual playback depends on the libVLC build, codec profile, device/driver decoder, bitrate, resolution and thermal limits. **4K playback is not guaranteed for every file or device.**

## Build Android

Open in Android Studio with JDK 17. Project uses Android Gradle Plugin 8.7.3, compile SDK 35 and libVLC Android 3.6.0. GitHub Actions builds a debug APK and publishes it as a workflow artifact only when the build succeeds.

## Build Linux desktop

Install Qt 6 Widgets, CMake, a C++17 compiler and libVLC development packages. On Ubuntu/Debian:

```bash
sudo apt install cmake ninja-build g++ qt6-base-dev libvlc-dev libvlccore-dev
cmake -S desktop -B build/desktop -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build build/desktop --parallel
```

Install the matching VLC/libVLC runtime on the target machine. The CI archive currently contains the executable, not a fully self-contained bundle.

## Project layout

- `app/` — Android application
- `desktop/` — Qt/libVLC desktop starter
- `index.html` — original browser prototype
- `docs/PRODUCT_SPEC.md` — full product requirements

## Licensing

Original project code is MIT. libVLC and other dependencies retain their own licenses and notices. Review licensing and redistribution obligations before bundling or shipping binaries.
