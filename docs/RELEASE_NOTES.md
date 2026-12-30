# Plyra 1.0.6

## Changes in 1.0.6
- Long-press the video to temporarily play at 2× speed; releasing restores the previously selected speed.
- Added two-finger pinch zoom (up to 3×). Selecting another aspect mode resets pinch zoom.
- Added **Auto (best fit)** as the default aspect mode. It uses VLC's best-fit scaling against the available video surface while preserving the video's aspect ratio; Crop, Stretch, 16:9, 4:3 and Original size remain available.
- Improved subtitle management with an explicit **Off** option, clear track selection, and external subtitle loading.

## Validation
- CI must pass before the tag/release is published.
- Pinch gestures, long-press timing, subtitle rendering and aspect modes still need physical-device validation.
- If the APK is signed with a temporary debug key, uninstall the previous build before installing this release.

---

# Plyra 1.0.5

## Changes in 1.0.5
- Casting device selection is automatic: removed the manual DLNA HTTP-address prompt from the Cast menu.
- Samsung and other DLNA/UPnP TVs should be selected from the discovered device list; HTTP streaming URLs remain internal to local-file casting and are not requested from the user.
- Chromecast and DLNA remain separate discovery/playback paths in the same Cast list.

## Validation
- CI must pass for the release to publish.
- Real Samsung TV/DLNA and Chromecast playback still require testing on a physical network.
- If the APK is signed with a temporary debug key, uninstall the previous build before installing this release.

---

# Plyra 1.0.4

## Changes in 1.0.4
- Windows: a Setup.exe installer with Start menu entry, optional desktop shortcut and uninstaller. The portable zip is still provided.
- Windows: plyra.exe now has the Plyra icon.

## Validation
- CI installs the Setup.exe silently, plays a test file with the installed copy and uninstalls it. It has not been tried on a physical PC.
- The installer is not code-signed, so Windows SmartScreen may warn: choose "More info", then "Run anyway".
- Casting is available on Android only.

---

# Plyra 1.0.3

## Changes in 1.0.3
- One tap on Cast now lists Chromecast and DLNA devices together. Before, DLNA was hidden behind a long press.
- The phone stops playing when a Chromecast takes over, and resumes from the same position when casting ends.
- "This device" now disconnects a Chromecast.

## Validation
- DLNA is tested on the CI emulator against a mock renderer. Chromecast and real TVs still need testing on a real network.
- Without repository signing secrets the APK uses a temporary debug key: uninstall the previous version first.

---

# Plyra 1.0.2

## Changes in 1.0.2
- Refreshed browser toolbar and address/search field with navigation, reload and progress feedback.
- Added locally stored bookmarks with add/remove and bookmark management.
- Corrected browser screen spacing around system-bar insets.
- Includes the 1.0.1 DLNA/UPnP discovery improvements already present on main.

## Validation
- GitHub Actions CI is the release gate for Android builds, Android emulator smoke test, Linux packaging and Windows packaging.
- Physical phone layout and real TV/renderer casting still require on-device/network testing.
- Android builds use a temporary debug signing key unless repository signing secrets are configured. Such APKs cannot update an installation signed with a different key.

---

# Plyra 0.6.0 (preview)

A media player built on libVLC. It is a **preview**: it has been tested on CI emulators, containers and runners, not
yet on physical phones or PCs.

**Updating on Android:** this build is signed with a temporary debug key unless a permanent key was configured, so
uninstall the previous version first.

## New in 0.6.0

- **Casting works in the background**, as in VLC and PLAYit: leaving the player (Back or Home) while casting keeps the
  cast going. A media notification with the cast icon, title, device name, pause/play and stop controls stays in the
  notification shade and on the lock screen; tapping it returns to the player. Headset and lock-screen media keys
  control the cast. Chromecast and DLNA both use it. Android asks once for the notification permission.
- **Device volume:** the phone's volume keys change the volume of a DLNA TV that offers volume control.
- **Cleaner layout:** the play button is exactly centred (three controls each side), Tools moved to the top bar next to
  Cast, and the top bar and control panel share the same margins. Cast shows a "connected" icon while casting.
- **Liquid glass only where it floats:** player controls, menus and the tab bar. Rows, tiles and the search field are
  solid cards, and the Stack view draws each item as a pile of cards.

## Also in the 0.5.0 preview

- **Compact player controls:** one translucent panel with the seek bar and a single row (previous, rotate, rewind,
  play, forward, aspect ratio, next, tools), about half the old height. Audio track, subtitles, speed, equalizer and
  video adjustments are in the new **Tools** button. Media fast-forward and rewind keys seek.
- **Cast button** in the player's top bar, separate from the More menu. It lists Chromecast devices and **DLNA / UPnP
  TVs and speakers** found on your network, and you can also add a DLNA device by its address. While casting, the
  play, pause, seek and next controls control the TV. Local files are sent through a small web server inside Plyra that
  runs only while casting, listens on the local network and uses a random address.
- **Rotation menu:** Automatic (follow system), Landscape, Portrait, Reverse landscape, Reverse portrait. Remembered.
- **Aspect ratio menu:** Fit, Crop to screen, Stretch, 16:9, 4:3, Original size.
- **Equalizer:** on/off, presets and ten adjustable bands plus pre-amp.
- **Video adjustments:** brightness, contrast, saturation and gamma, with Black and white and Vivid presets. Applying
  restarts the picture at the same position and uses software decoding while an adjustment is active.
- **More menu:** sleep timer (15 to 90 minutes), repeat (off, this file, playlist) and start from the beginning.

## Also in the 0.4.0 preview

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
| Android 6.0+ (most phones) | `plyra-0.6.0-android-arm64-v8a.apk` | Package `com.simbuild.plyra`, version 0.6.0 (code 6) |
| Android 6.0+ (older 32-bit phones) | `plyra-0.6.0-android-armeabi-v7a.apk` | Same app, 32-bit |
| Windows 10/11 x86_64 | `plyra-0.6.0-windows-x86_64.zip` | Unzip anywhere and run `plyra.exe`. Not code-signed, so SmartScreen may warn |
| Linux x86_64 | `plyra-0.6.0-linux-x86_64.AppImage` | Bundles Qt and VLC. Needs glibc 2.39 or newer |
| Debian/Ubuntu 24.04 x86_64 | `plyra-0.6.0-linux-amd64.deb` | Uses the system's Qt and VLC |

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
  casting to a real Chromecast or TV (including background casting and its notification on real phones), whether the equalizer is audible, sleep timer and repeat, OpenSubtitles download, external audio and subtitle loading on Android, delay adjustment, speed and
  aspect controls, subtitle styling, brightness and double-tap gestures, long playback sessions.
- Codec support depends on libVLC and the device; not every 4K file will play smoothly.
- DLNA casting is Plyra's own implementation (libVLC 3 has none). It was tested against a software mock of a TV, not a real TV, so some TVs may reject some formats. Finding TVs automatically (SSDP) has not been tested; "Add DLNA device by address" is the tested path. Subtitles are not sent to the TV.
- Matching subtitle files are not auto-detected for files opened from the Android library or file picker.
- Desktop apps have no network browsing, casting, subtitle download or subtitle styling.
- No macOS or iOS build.

## Licences

The packages include libVLC, FFmpeg and (on desktop) Qt. Some bundled VLC modules are GPL, so redistributing these
binaries must follow the GPL. See `THIRD_PARTY_NOTICES.md`.

Per-feature status: `docs/FEATURE_STATUS.md`.
