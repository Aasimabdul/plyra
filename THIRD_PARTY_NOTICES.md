# Third-party notices

Plyra's own source is MIT licensed. The binaries it ships also contain the software below, which keeps its own licence.

| Component | Used in | Licence | Source |
|---|---|---|---|
| libVLC and VLC modules (VideoLAN) | Android, Windows, Linux AppImage | LGPL-2.1+ core; some modules GPL-2.0+ | https://code.videolan.org/videolan/vlc |
| libvlc-android (`org.videolan.android:libvlc-all`) | Android | LGPL-2.1+, bundles GPL components | https://code.videolan.org/videolan/libvlcjni |
| FFmpeg and codec libraries used by VLC | all packages | LGPL/GPL depending on build | https://ffmpeg.org |
| Qt 6 (Widgets, GUI, Core) | Windows, Linux AppImage | LGPL-3.0 | https://code.qt.io |
| AndroidX libraries, Kotlin standard library | Android | Apache-2.0 | https://android.googlesource.com / https://github.com/JetBrains/kotlin |

Because the packaged playback engine includes GPL-licensed modules, **redistributing the Plyra binaries must comply with
the GPL** (including making corresponding source available). Plyra's source is public; the third-party sources are at the
links above. Windows packages list the exact bundled package versions in `licenses/bundled-package-versions.txt`; their
build recipes and sources are published at https://packages.msys2.org. Linux AppImage components come from the Ubuntu
24.04 archive (`apt-get source`). This summary is not legal advice.

Qt libraries are dynamically linked and can be replaced in the package folder.
