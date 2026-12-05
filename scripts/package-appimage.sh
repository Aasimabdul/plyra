#!/usr/bin/env bash
# Builds a self-contained AppImage (Qt + libVLC + VLC plugins) from build/desktop. Run on Ubuntu 24.04.
set -euo pipefail
version="$1"
appdir="$PWD/build/AppDir"
rm -rf "$appdir"
DESTDIR="$appdir" cmake --install build/desktop --prefix /usr
mkdir -p "$appdir/usr/lib/vlc"
cp -r /usr/lib/x86_64-linux-gnu/vlc/plugins "$appdir/usr/lib/vlc/plugins"
# Not used by Plyra: VLC's own interfaces, scripting and control modules.
rm -rf "$appdir/usr/lib/vlc/plugins/"{gui,control,lua} "$appdir/usr/lib/vlc/plugins/plugins.dat"

tools="$PWD/build/tools"
mkdir -p "$tools"
base=https://github.com/linuxdeploy
curl -fsSL -o "$tools/linuxdeploy" "$base/linuxdeploy/releases/download/1-alpha-20250213-2/linuxdeploy-x86_64.AppImage"
curl -fsSL -o "$tools/linuxdeploy-plugin-qt" "$base/linuxdeploy-plugin-qt/releases/download/1-alpha-20250213-1/linuxdeploy-plugin-qt-x86_64.AppImage"
chmod +x "$tools"/linuxdeploy*
export APPIMAGE_EXTRACT_AND_RUN=1 PATH="$tools:$PATH" QMAKE=/usr/bin/qmake6
export OUTPUT="plyra-$version-linux-x86_64.AppImage"

deps=()
while IFS= read -r plugin; do deps+=(--deploy-deps-only "$plugin"); done < <(find "$appdir/usr/lib/vlc/plugins" -name '*.so')
mkdir -p dist
cd dist
"$tools/linuxdeploy" --appdir "$appdir" "${deps[@]}" --plugin qt \
  --desktop-file "$appdir/usr/share/applications/plyra.desktop" \
  --icon-file "$appdir/usr/share/icons/hicolor/scalable/apps/plyra.svg" --output appimage
ls -l "$OUTPUT"
