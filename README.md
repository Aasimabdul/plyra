# Veylo (formerly Mplayer)

**Every Frame. Your Way.**  
A minimal, privacy-first media player project targeting Android, Windows, and Linux.

> **Status:** The current `main` branch is still a browser-only HTML prototype. It does not yet provide native codec coverage, SMB/FTP browsing, UPnP discovery, or device casting. The product direction and native-engine plan are documented below; these features must not be presented as implemented until they are built and tested.

## Product direction

Veylo combines a clean VLC-style media library, MX Player-style playback controls, and PLAYit-style web playback in a compact interface.

- **Minimal library:** Videos, folders, recent items, search, resume playback.
- **Player controls:** Tap-to-show controls, seeking, speed, audio/subtitle track selection, subtitle styling and synchronization, gesture controls, fullscreen.
- **Web player:** In-app browser/search and opening supported media URLs. Site restrictions, DRM, and browser compatibility still apply.
- **Network sources:** FTP, SMB/Samba, UPnP/DLNA media-server browsing and direct playback.
- **Casting:** Discover and send supported media to DLNA/UPnP renderers; Chromecast support depends on the chosen native integration.
- **Formats:** MKV, MP4, AVI, WebM and other formats/codecs supported by the selected playback engine, including multiple audio and subtitle tracks where the stream provides them.
- **Privacy:** Local-first library, no mandatory account, credentials stored securely, and no telemetry by default.

## Architecture direction

Use a native playback engine rather than relying on the browser's `<video>` element for core playback. **libVLC** is the leading candidate because it supports broad codec/protocol coverage and network browsing, including SMB, FTP and UPnP/DLNA. See [VideoLAN's libVLC overview](https://images.videolan.org/vlc/libvlc.html).

Keep the UI separate from playback and networking so the interface stays minimal without faking unavailable capabilities. See [docs/PRODUCT_SPEC.md](docs/PRODUCT_SPEC.md).

## Current prototype

The current `index.html` provides a browser-only local-file player with basic controls. Browser codec and security limitations mean it is **not** yet the full Veylo app described above.

## Run the prototype

Open `index.html` in a modern browser. No build step is required for this prototype. GitHub Pages can host the UI, but hosting it does not add native playback, SMB/FTP access, LAN discovery, or casting.

## Development principles

1. Audit existing code and preserve working behavior.
2. Build real integrations; do not display fake discovery results or success states.
3. Request credentials only when needed and never log passwords.
4. Test local playback, network authentication, stream seeking, subtitles, and casting on real targets.
5. Publish installers/releases only after builds and tests pass.

## License

MIT for the original project code. Any bundled playback engine, codecs, and third-party dependencies must retain their own notices and comply with their respective licenses. Review libVLC's licensing and distribution requirements before shipping binaries.
