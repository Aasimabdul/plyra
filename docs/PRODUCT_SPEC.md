# Plyra Product & Engineering Specification

## App identity

- Product name: **Plyra Player**
- Android application ID: `com.simbuild.plyra`
- GitHub repository rename is a separate repository-level action; this document does not change the repository URL.

## Product promise

A minimal, fast media player whose simple surface hides powerful playback features. Dark navy surfaces, restrained cyan accent, readable typography, compact controls, and no cluttered toolbars.

## Primary navigation

- **Home:** Continue watching, recently played, and quick actions.
- **Videos:** Local video library with list/grid toggle and sorting.
- **Folders:** Browse local storage with permission-aware access.
- **Network:** Saved servers and discovery for supported local-network services.
- **Web:** Search/address bar plus a browser surface for sites and direct media URLs.
- **Cast:** Available renderers and current connection status.
- **Settings:** Playback, subtitles, audio, network, privacy, and appearance.

Use a bottom navigation bar on phone-sized layouts and a narrow sidebar on desktop. The player itself should be immersive: controls fade after inactivity, with an explicit tap to reveal them again.

## Playback requirements

- Target containers/codecs include MKV, MP4, MOV/QuickTime, AVI, WebM, MPEG-TS and common audio formats; video codecs include H.264/AVC and H.265/HEVC, with 4K/UHD and high-bitrate playback where the platform, decoder, device thermals, and source permit. Treat codec/container combinations separately: an extension alone does not guarantee a playable file.
- Native playback engine with hardware decoding where supported and software fallback. Prefer libVLC after validating the platform binaries, licensing, hardware-decoding paths, and packaging size.
- File and stream playback, playlist/queue, resume position, chapter support where available, and skip controls.
- Track selection for embedded audio and subtitles; external audio-track loading (for example, matching audio files where supported); external subtitle loading; subtitle size, color, outline/background, delay, and synchronization controls.
- Subtitle discovery/download: let users search by title or file hash through a configured subtitle provider, preview language/release metadata, choose a result, download and attach it to the current video. Show attribution/provider terms, handle rate limits and no-results/errors, and never silently download or execute arbitrary files. External subtitle downloads require network access and may require provider credentials/API access; do not claim universal availability.
- Playback speed and audio delay; gesture controls must be discoverable and configurable.
- Robust loading, unsupported-format, permission, authentication, and network-timeout states. Never claim a stream is playing until the engine reports playback.
- Do not promise every codec unconditionally: support depends on the engine build, platform codecs, licensing, and the input stream.

## Web player and search

- A URL/search field and in-app browser view.
- Open direct media URLs in the native playback engine when the URL is accessible and the format/protocol is supported.
- Web pages can use DRM, site-specific scripts, authentication, or anti-embedding rules; do not promise arbitrary website extraction or bypass restrictions.
- Keep browser cookies and playback credentials separate from network-share credentials.

## Network sources

### FTP
Allow adding a server by host, port, and optional username/password; browse directories and stream supported files. Prefer FTPS when supported. Explain that plain FTP does not encrypt credentials or traffic.

### SMB/Samba
Allow manual server/share entry and credential prompts; browse directories and stream supported files without copying them first. Prefer SMB2/SMB3; do not enable obsolete SMB1 by default. Save credentials only with explicit user consent and use OS-backed secure storage.

### UPnP/DLNA
Discover media servers on the local network, browse their content directories, and play selected resources. Provide a manual refresh and clear empty/error states; multicast discovery may not work across VLANs, guest Wi-Fi, or restrictive routers.

### Network playback behavior
Support cancellation, timeouts, reconnect, buffering status, and useful errors. Avoid logging credentials or full authenticated URLs. Do not write fake devices or demo results into production UI.

## External audio and subtitle UX

- Player menu entries: **Audio track**, **Add audio file**, **Subtitle track**, **Load subtitle**, **Download subtitles**, and **Subtitle sync**.
- External audio is supported only for formats and synchronization modes the selected engine can reliably handle; test offset/sync, seeking, and duration mismatches.
- Subtitle downloads should be opt-in and user initiated, with language selection and clear progress/errors. Preserve the original video file and save downloaded subtitle files separately unless the user explicitly chooses otherwise.

## Casting

- Discover DLNA/UPnP renderers and show renderer name, availability, and current playback state when the protocol exposes it.
- Distinguish **play on this device** from **send media to another device**.
- Casting requires a target device and a compatible stream/transport; local file paths may not be accessible to the target without a streaming bridge.
- Chromecast requires a separate compatible integration and should not be described as supported until implemented and tested.

## Suggested architecture

- **Presentation:** shared design tokens and responsive UI; views should not implement protocol logic.
- **Playback facade:** one API for open/play/pause/seek/volume/speed/tracks/subtitles/errors.
- **Playback backend:** evaluate libVLC first for broad formats, network streams, SMB/FTP/NFS and UPnP/DLNA. Keep backend-specific code behind the facade.
- **Network providers:** distinct FTP, SMB, and UPnP/DLNA providers with credential handling and cancellable operations.
- **Web module:** embedded browser plus URL handoff to the playback facade.
- **Casting module:** renderer discovery, capability checks, playback handoff, and state synchronization.
- **Library/history:** local database with resume positions and user-managed history.
- **Platform adapters:** Android, Windows, and Linux permissions, secure credential storage, file pickers, lifecycle, and packaging.

### Platform implementation note

The current repository contains only `index.html` and `README.md`. A browser-only page cannot provide reliable native SMB/FTP browsing, arbitrary codec support, LAN device discovery, or system-level casting. A real cross-platform app requires native application shells and playback/network integrations. Choose and validate the UI framework and libVLC distribution per target before committing to packaging.

## Delivery milestones

1. **M1 — Foundation:** choose platform shells, playback backend, licenses, app identity, CI and test fixtures.
2. **M2 — Local playback:** file/folder library, playlists, resume, track selection, subtitles, gestures, accessibility.
3. **M3 — Network:** FTP and SMB authentication/browsing; UPnP/DLNA server discovery and direct playback.
4. **M4 — Web:** in-app search/browser, supported direct-media handoff, safe URL handling.
5. **M5 — Casting:** DLNA renderer support; evaluate Chromecast integration separately.
6. **M6 — Release:** test Windows/Linux/Android builds, real codecs, credentials, network failures, subtitle edge cases, and casting before publishing installers.

## Acceptance checklist

- [ ] No fabricated network servers or cast devices.
- [ ] Local playback tested with MP4/H.264, MKV, HEVC where supported, and files with multiple audio/subtitle tracks.
- [ ] External SRT/VTT and embedded subtitles tested, including timing/sync.
- [ ] FTP and SMB valid/invalid credentials, cancellation, timeout and reconnect tested.
- [ ] UPnP discovery tested on a real LAN and in a network where discovery is blocked.
- [ ] Cast handoff and disconnect tested against real target devices.
- [ ] Web page restrictions and unsupported URLs produce clear errors.
- [ ] Build artifacts and release tags are created only after successful CI and platform smoke tests.
