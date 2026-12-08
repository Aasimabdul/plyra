# Plyra 0.6.0 feature status

**Tested** means an automated check or a reviewed screenshot confirmed it. Android tests ran an x86_64 build of the
release configuration on an Android 14 emulator. The ARM APKs have not been installed on a device, and audible sound
has not been verified on any platform.

## Android

| Feature | Status |
|---|---|
| Local video playback: H.264 MKV, HEVC MP4, VP9 WebM; MP3 audio | Implemented and tested |
| MOV, AVI, AV1, 4K | Implemented but not runtime-tested |
| Hardware decoding with software fallback (libVLC) | Implemented but not runtime-tested |
| Damaged file error message | Implemented and tested |
| Resume position, continue watching | Implemented and tested |
| Pause on background, return, rotation | Implemented and tested |
| Audio focus and headphone-unplug handling | Implemented but not runtime-tested |
| Audio-only background playback | Not implemented: playback pauses when the app is hidden; needs a media service |
| Embedded audio track list and switching | Implemented and tested |
| Embedded SRT subtitle selection and display | Implemented and tested |
| External audio and subtitle files | Implemented but not runtime-tested |
| WebVTT, ASS/SSA subtitles | Implemented but not runtime-tested |
| Audio and subtitle delay; subtitle size, colour, background, position | Implemented but not runtime-tested |
| Automatic discovery of matching subtitle files | Partially implemented: not for library or file-picker (`content://`) sources |
| OpenSubtitles search and download (user's own API key) | Implemented but not runtime-tested: no API key available |
| Seek buttons, volume swipe, control lock, picture-in-picture | Implemented and tested |
| Play/pause media keys (injected key events) | Implemented and tested |
| Double-tap and swipe seek, brightness swipe, previous/next, speed, aspect modes | Implemented but not runtime-tested |
| Home screen listing all videos, playback from it | Implemented and tested |
| Home List, Stack and Grid views, remembered; video thumbnails (Android 14 only) | Implemented and tested |
| Ten MuPlayer themes, remembered; Liquid Glass switch; stacked glass menus | Implemented and tested |
| Blur behind menus (Android 12+, where the device allows it) | Implemented but not runtime-tested |
| Wave seek bar and glass player controls | Implemented and tested |
| Audio-file artwork panel; ambient lighting and theme transition animation from MuPlayer | Artwork panel implemented but not runtime-tested; ambient lighting and transitions not implemented |
| Folders tab (videos and songs; open a folder, go back) | Implemented and tested |
| Search, sort, refresh, rescan on media changes; removable storage; very large libraries | Implemented but not runtime-tested |
| Small-phone and tablet layouts | Implemented and tested (same single-column layout; no tablet-specific design) |
| FTP browsing and playback | Implemented and tested |
| HTTP, RTSP URL playback; SFTP, SMB, NFS browsing | Implemented but not runtime-tested |
| UPnP/DLNA discovery and browsing | Implemented but not runtime-tested |
| DLNA renderer output (own UPnP control point plus a local HTTP server with Range) | Implemented; control and file serving tested against a mock renderer, not a real TV; automatic discovery not tested |
| Separate Cast button in the player | Implemented and tested |
| Rotation menu and aspect ratio menu | Implemented and tested |
| Equalizer (presets and bands) | Applied to the engine and tested; audible effect not verified |
| Video brightness/contrast/saturation/gamma | Implemented and tested (black and white and reset checked on screenshots; uses software decoding while active; the restart on Apply is visible) |
| Casting in the background with a media notification, stop and pause from the notification and media keys | Tested against the mock DLNA renderer on the CI emulator; Chromecast background casting built the same way but not tested |
| DLNA device volume from the volume keys | Implemented and tested against the mock; real TVs untested |
| Sleep timer, repeat modes | Implemented but not runtime-tested |
| Chromecast | Implemented but not runtime-tested: needs a real receiver |
| Network credentials | Partially implemented: asked when needed, not saved, no server profiles |
| Web page browser that opens direct media links | Implemented but not runtime-tested |
| Splash screen | Partially implemented: Android's default system splash only |

## Windows and Linux

| Feature | Status |
|---|---|
| Packaged app decodes H.264 MKV, HEVC, VP9, MP3 | Implemented and tested |
| External subtitle attach | Implemented and tested |
| Window start and clean exit | Implemented and tested (Windows); Linux window reviewed from a local build |
| Audio and subtitle track menus, external audio, delays | Implemented but not runtime-tested |
| Seeking, speed, aspect, fullscreen, volume, shortcuts, drag and drop | Implemented but not runtime-tested |
| Recent list, search, folder playlist, resume, URL playback | Implemented but not runtime-tested |
| Windows portable zip | Implemented and tested on a GitHub Windows Server 2025 runner with a clean `PATH`, not a fresh Windows install |
| Linux AppImage and .deb | Implemented and tested in Arch and Ubuntu 24.04 containers |
| Installer, code signing | Not implemented: no signing certificate |
| Network browsing, casting, subtitle download and styling | Not implemented on desktop |

## Not done

- Memory and CPU profiling, long playback sessions, large libraries.
- Full licence audit of every transitive dependency (main components are in `THIRD_PARTY_NOTICES.md`).
- Tablet and desktop frames in Figma.
