# Plyra Player

**Every Frame. Every Format.** Minimal dark-navy/cyan media player project. Android package: `com.simbuild.plyra`.

## Implemented milestones

### Android native player
- Native libVLC playback engine and Android document picker.
- Play/pause, seek bar, ±10-second seek and 0.5×–2× speed.
- Embedded audio-track and subtitle-track selection.
- External audio and subtitle file pickers (attachment support depends on media/engine behaviour).
- Direct URL playback entry for supported HTTP(S), RTSP, FTP and SMB media URLs.
- Basic horizontal swipe seeking.
- In-app WebView with address/search bar.

### Linux desktop starter
- Qt 6 + libVLC native player in `desktop/`.
- Open local files or direct network media URLs.
- Play/pause, seeking, speed control, embedded audio/subtitle selection and external audio/subtitle attachment.
- Web search opens the system browser.
- A GitHub Actions workflow builds and uploads a Linux x86-64 archive; this is a runtime-dependent archive, not a self-contained installer.

## Not complete yet

This is an active implementation, not a finished VLC replacement. Builds and playback still need verification on real devices and desktop distributions. The following requested features remain incomplete:
- FTP/SMB folder browsing and secure saved server profiles (currently direct media URL entry only).
- UPnP/DLNA discovery, browsing and renderer casting.
- Chromecast support.
- Automated subtitle search/download provider integration.
- Full Windows desktop build and installer.
- Robust subtitle/audio delay controls, library/history, background playback, exhaustive codec/device tests and signed releases.

## Format support and 4K

The native libVLC engine targets formats including MKV, MP4, MOV, AVI, H.264/AVC and H.265/HEVC. Actual playback depends on the libVLC build, codec profile, device/driver decoder, bitrate, resolution and thermal limits. **4K playback is not guaranteed for every file or device.**

## Build Android

Open in Android Studio with JDK 17. Project uses Android Gradle Plugin 8.7.3, compile SDK 35 and libVLC Android 3.6.0. The GitHub Actions workflow builds a debug APK and publishes it as a workflow artifact when successful.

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
