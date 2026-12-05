# Plyra 0.4.0 (preview)

A media player built on libVLC. It is a **preview**: it has been tested on CI emulators, containers and runners, not
yet on physical phones or PCs.

**Updating on Android:** this build is signed with a temporary debug key unless a permanent key was configured, so
uninstall the previous version first.

## New in 0.4.0

- **Ten themes from MuPlayer:** Navy Blue (default), System Adaptive, Neon Blue, AMOLED Black, Pure White, Purple
  Galaxy, Emerald Forest, Sunset Amber, Crimson Red and Arctic Cyan. Choose in Settings → Theme.
- **Liquid Glass:** translucent cards, floating tab bar and player panels (can be turned off). Android 12+ devices that
  allow it also blur behind menus.
- New menu style: panels that rise from the bottom with stacked translucent layers, used for every menu and dialog.
- New player controls with a wave seek bar, and an artwork panel for audio files.
- Themes are Android only; the Windows and Linux player looks the same as before.

## Also new since 0.2.0

- The Android Home screen lists every video on the device, with continue watching above it.
- New **Folders** tab. It replaces the old Library tab; songs are listed inside their folders.
- Choose how Home shows videos: **List**, **Stack** (large cards) or **Grid**, with video thumbnails.
- "Open media" and "Refresh" are buttons at the top of the screen. The list rescans when media on the device changes.

## Downloads

| Platform | File | Notes |
|---|---|---|
| Android 6.0+ (most phones) | `plyra-0.4.0-android-arm64-v8a.apk` | Package `com.simbuild.plyra`, version 0.4.0 (code 4) |
| Android 6.0+ (older 32-bit phones) | `plyra-0.4.0-android-armeabi-v7a.apk` | Same app, 32-bit |
| Windows 10/11 x86_64 | `plyra-0.4.0-windows-x86_64.zip` | Unzip anywhere and run `plyra.exe`. Not code-signed, so SmartScreen may warn |
| Linux x86_64 | `plyra-0.4.0-linux-x86_64.AppImage` | Bundles Qt and VLC. Needs glibc 2.39 or newer |
| Debian/Ubuntu 24.04 x86_64 | `plyra-0.4.0-linux-amd64.deb` | Uses the system's Qt and VLC |

Checksums are in `SHA256SUMS.txt`.

## Also in this app

- Android: new application icon, edge-to-edge layout, headset/keyboard media keys, local library (videos, music, folders, search, sort), continue watching with progress, audio and
  subtitle track menus, external audio and subtitle files, audio and subtitle delay, subtitle appearance settings,
  playback speed, aspect modes, seek, volume and brightness gestures, control lock, picture-in-picture,
  network URL playback, FTP/SMB folder browsing, LAN discovery, Chromecast output, optional OpenSubtitles download
  with your own API key.
- Android download size roughly halved compared with the previous build (per-architecture APKs, compressed native
  libraries, code and resource shrinking). Installed size is larger than the download because Android extracts the
  libraries.
- Windows and Linux: new desktop player with playlist/recent list, track menus, external files, delays, speed,
  aspect ratio, fullscreen, resume and keyboard shortcuts.

## What was tested automatically

- Android 14 emulator, x86_64 build of the release configuration (the ARM APKs themselves have not been installed on a
  device): Home video list, all ten themes, the Liquid Glass switch, List, Stack and Grid views, thumbnails, Folders tab, library playback, audio and subtitle track selection, seeking, lock,
  picture-in-picture, background and return, resume, H.264/MKV, HEVC, VP9, MP3, damaged file, FTP browsing and
  playback, small-phone and tablet sizes.
- Linux and Windows: the packaged app decodes the same test files and attaches an external subtitle. Linux was
  tested in clean Ubuntu (.deb) and Arch (AppImage) containers, Windows with a clean `PATH`.

## Known limitations

- **Android updates:** unless the release was signed with a permanent key, each build has its own debug key and you
  must uninstall the old version before installing a new one.
- **Audible sound has not been verified on any platform**; the test machines have no real audio output.
- Not tested at all: hardware decoding and 4K on real devices, headset and Bluetooth buttons, SMB, UPnP discovery,
  Chromecast, OpenSubtitles download, external audio and subtitle loading on Android, delay adjustment, speed and
  aspect controls, subtitle styling, brightness and double-tap gestures, long playback sessions.
- Codec support depends on libVLC and the device; not every 4K file will play smoothly.
- DLNA media servers can be browsed, but sending playback to a DLNA TV is not supported (libVLC 3 limitation).
- Matching subtitle files are not auto-detected for files opened from the Android library or file picker.
- Desktop apps have no network browsing, casting, subtitle download or subtitle styling.
- No macOS or iOS build.

## Licences

The packages include libVLC, FFmpeg and (on desktop) Qt. Some bundled VLC modules are GPL, so redistributing these
binaries must follow the GPL. See `THIRD_PARTY_NOTICES.md`.

Per-feature status: `docs/FEATURE_STATUS.md`.
