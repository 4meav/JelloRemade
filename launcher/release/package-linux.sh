#!/usr/bin/env bash
# Builds the Linux launcher (x86_64) and puts the two Linux release files in launcher/release/out/:
#   jello-launcher-<version>-linux-x86_64.AppImage   the main download: one file, no libfuse2 needed
#   jello-launcher-<version>-linux-x86_64.tar.gz     the program, jello.desktop and the icon
# plus VERSION and SHA256SUMS for make-release.ps1 -WithCi. Built on Debian 11 (as CI does) it runs on glibc 2.31
# and newer: Ubuntu 20.04+, Fedora, Arch, SteamOS.
#
# Usage: launcher/release/package-linux.sh [version]     (no version: a test build named after Cargo's version)
# Needs cargo, a C compiler (the vendored libdbus), mksquashfs (squashfs-tools) and curl.
#
# The AppImage starts with the static type2 runtime (github.com/AppImage/type2-runtime): APPIMAGE_RUNTIME=<file>, or
# it is downloaded from APPIMAGE_RUNTIME_URL. Its SHA-256 is printed; with APPIMAGE_RUNTIME_SHA256 set, any other
# file stops the build.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
launcher="$(dirname "$here")"
version="${1:-}"
if [ -n "$version" ] && ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
    echo "package-linux: version '$version' is not like 6.0.0 or 6.0.0-beta.5" >&2
    exit 1
fi
cargo_version="$(sed -n 's/^version = "\(.*\)"/\1/p' "$launcher/crates/jello-launcher/Cargo.toml" | head -1)"
name_version="${version:-$cargo_version}"
target_dir="${CARGO_TARGET_DIR:-$launcher/target}"
work="$target_dir/package-linux"
out="$here/out"
rm -rf "$work"
mkdir -p "$work" "$out"

if [ -n "$version" ]; then export JELLO_VERSION="$version"; fi
# no folder of the build machine in the program (later mappings win)
export CARGO_ENCODED_RUSTFLAGS="--remap-path-prefix=$HOME=home"$'\x1f'"--remap-path-prefix=$launcher=jello"
cargo build --release --locked -p jello-launcher --manifest-path "$launcher/Cargo.toml"
bin="$work/jello-launcher"
install -m 755 "$target_dir/release/jello-launcher" "$bin"
strip "$bin"
"$bin" --help > /dev/null

base="jello-launcher-$name_version-linux-x86_64"

# .tar.gz: one folder with the program, the apps-menu entry and its icon
tdir="$work/$base"
mkdir -p "$tdir"
install -m 755 "$bin" "$tdir/jello-launcher"
install -m 644 "$here/linux/jello.desktop" "$tdir/jello.desktop"
install -m 644 "$here/icons/jello-256.png" "$tdir/jello.png"
tar -C "$work" --owner=0 --group=0 --numeric-owner -czf "$out/$base.tar.gz" "$base"

# AppImage: an AppDir (AppRun, jello.desktop, jello.png) as squashfs after the runtime
appdir="$work/AppDir"
mkdir -p "$appdir/usr/bin" "$appdir/usr/share/applications"
install -m 755 "$bin" "$appdir/usr/bin/jello-launcher"
install -m 644 "$here/linux/jello.desktop" "$appdir/jello.desktop"
install -m 644 "$here/linux/jello.desktop" "$appdir/usr/share/applications/jello.desktop"
install -m 644 "$here/icons/jello-256.png" "$appdir/jello.png"
cp "$appdir/jello.png" "$appdir/.DirIcon"
for n in 16 24 32 48 64 128 256; do
    mkdir -p "$appdir/usr/share/icons/hicolor/${n}x${n}/apps"
    install -m 644 "$here/icons/jello-$n.png" "$appdir/usr/share/icons/hicolor/${n}x${n}/apps/jello.png"
done
cat > "$appdir/AppRun" <<'RUN'
#!/bin/sh
here="$(dirname "$(readlink -f "$0")")"
exec "$here/usr/bin/jello-launcher" "$@"
RUN
chmod 755 "$appdir/AppRun"

runtime="${APPIMAGE_RUNTIME:-}"
if [ -z "$runtime" ]; then
    url="${APPIMAGE_RUNTIME_URL:-https://github.com/AppImage/type2-runtime/releases/download/continuous/runtime-x86_64}"
    runtime="$work/runtime-x86_64"
    curl --proto '=https' --tlsv1.2 -fsSL -o "$runtime" "$url"
fi
got="$(sha256sum "$runtime" | cut -d' ' -f1)"
echo "package-linux: AppImage runtime SHA-256 $got"
if [ -n "${APPIMAGE_RUNTIME_SHA256:-}" ] && [ "$got" != "$APPIMAGE_RUNTIME_SHA256" ]; then
    echo "package-linux: the AppImage runtime is not the expected file (want $APPIMAGE_RUNTIME_SHA256)" >&2
    exit 1
fi
mksquashfs "$appdir" "$work/AppDir.squashfs" -all-root -noappend -no-xattrs -comp zstd -quiet
cat "$runtime" "$work/AppDir.squashfs" > "$out/$base.AppImage"
chmod 755 "$out/$base.AppImage"
# runs without FUSE too (CI containers have none)
APPIMAGE_EXTRACT_AND_RUN=1 "$out/$base.AppImage" --help > /dev/null

printf '%s\n' "$name_version" > "$out/VERSION"
(cd "$out" && sha256sum "$base.AppImage" "$base.tar.gz" > SHA256SUMS && cat SHA256SUMS)
echo "package-linux: done, in $out"
