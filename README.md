# Plyra Player

**Every Frame. Every Format.** A minimal media player project targeting Android, Windows and Linux.

## Android native starter

The repository now contains an Android application module with application ID **`com.simbuild.plyra`**, using libVLC for native playback.

Implemented in the Android starter:
- Open local media using Android's document picker.
- libVLC playback engine with hardware-decoder preference and network/file caching options.
- Play/pause, ±10-second seeking, seek bar and playback-speed selection (0.5×–2×).
- Select embedded audio tracks and subtitle tracks.
- Load external subtitle files and attempt to attach an external audio file.
- Open a direct media/network URL manually (for example a supported HTTP/RTSP/FTP/SMB URL).
- Basic horizontal swipe seeking and a dark navy/cyan interface.

## Not implemented or not verified yet

This is an initial implementation milestone, **not a finished release**. A successful Android/desktop build and device playback test have not yet been verified in this environment.

- Automatic FTP/SMB directory browsing and credential-safe saved servers.
- UPnP/DLNA server discovery, browsing and renderer casting.
- Chromecast integration.
- Subtitle search/download provider integration.
- Full in-app web browser/search and site compatibility.
- Windows and Linux native desktop applications/installers.
- External audio attachment behavior across formats/devices and robust subtitle sync controls.
- Automated tests, device compatibility checks, signing and release artifacts.

## Playback expectations

The native engine targets broad formats such as MKV, MP4, MOV, AVI, H.264/AVC and H.265/HEVC. Actual playback depends on the bundled engine build, source codec profile, device decoder, bitrate, resolution and thermals. No player can guarantee every 4K file on every device.

## Build Android

Open the repository in Android Studio with JDK 17 and allow Gradle to sync. The project uses Android Gradle Plugin 8.7.3, compile SDK 35 and libVLC Android 3.6.0. The first build requires network access to download dependencies. If the build fails, capture the Gradle output and fix it before publishing an APK.

## Project layout

- `app/` — native Android application
- `app/src/main/java/com/simbuild/plyra/MainActivity.kt` — player controller
- `app/src/main/res/layout/activity_main.xml` — player UI
- `index.html` — original browser prototype
- `docs/PRODUCT_SPEC.md` — full product and engineering requirements

## License

Original project code is MIT. libVLC and other dependencies retain their own licenses and notices; review licensing and redistribution requirements before shipping binaries.
