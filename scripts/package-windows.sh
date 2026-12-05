#!/usr/bin/env bash
# Run inside MSYS2 UCRT64 after building. Produces a portable folder containing only what Plyra needs.
set -euo pipefail
version="$1"
dist="dist/plyra-$version-windows-x86_64"
rm -rf "$dist" && mkdir -p "$dist"
cp build/desktop/plyra.exe "$dist/"
windeployqt6 --no-translations --no-system-d3d-compiler --no-opengl-sw "$dist/plyra.exe"

plugins=$(dirname "$(find /ucrt64/lib/vlc /ucrt64/bin/plugins -name 'libfilesystem_plugin.dll' 2>/dev/null | head -1)")
plugins=$(dirname "$plugins")
echo "VLC plugins: $plugins"
cp -r "$plugins" "$dist/plugins"
# VLC's own Qt/skins interface is not used by Plyra (and would drag in a second Qt).
rm -rf "$dist/plugins/gui" "$dist/plugins/plugins.dat" "$dist/plugins/control" "$dist/plugins/lua"

# Plugins linked to SDL 1.2 (sdl12-compat) load SDL2 at run time and show an error box when it is absent.
# Plyra does not need them: Windows audio output and still-image decoding have other plugins.
find "$dist/plugins" -name '*.dll' | while read -r file; do
  imports=$(objdump -p "$file")
  if grep -qiE 'DLL Name: SDL(_image)?\.dll' <<<"$imports"; then echo "dropping SDL 1.2 plugin $(basename "$file")"; rm "$file"; fi
done

# Resolve the real dependency closure of the exe and every plugin; copy only MinGW-provided DLLs.
find "$dist" -name '*.exe' -o -name '*.dll' | while read -r file; do
  ntldd -R "$file" 2>/dev/null
done | awk '$2 == "=>" {print $3}' | grep -i 'ucrt64[\\/]bin' | sort -u | while read -r dll; do
  cp -n "$(cygpath -u "$dll")" "$dist/" || true
done

# Every non-system import must now resolve from inside the package.
missing=$(find "$dist" -name '*.exe' -o -name '*.dll' | while read -r file; do ntldd "$file" 2>/dev/null; done |
  grep -i 'not found' | grep -viE '(api|ext)-ms-' | awk '{print $1}' | sort -u || true)  # grep exits 1 when nothing is missing
echo "unresolved imports: ${missing:-none}"

cp README.md THIRD_PARTY_NOTICES.md "$dist/"
mkdir -p "$dist/licenses"
cp -r /ucrt64/share/licenses/{vlc,qt6-base,ffmpeg} "$dist/licenses/" 2>/dev/null || true
pacman -Q | grep '^mingw-w64-ucrt' > "$dist/licenses/bundled-package-versions.txt"
echo "files: $(find "$dist" -type f | wc -l), size: $(du -sh "$dist" | cut -f1)"
