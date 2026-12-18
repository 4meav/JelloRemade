#!/usr/bin/env bash
# Builds Jello.app for Apple silicon and Intel (one universal program), signs it ad hoc and puts the two Mac release
# files in launcher/release/out/:
#   jello-launcher-<version>-macos-universal.dmg   for people: drag Jello to Applications
#   jello-launcher-<version>-macos-universal.zip   for the updater (made by ditto, so the signature survives)
# plus VERSION and SHA256SUMS for make-release.ps1 -WithCi.
#
# Usage: launcher/release/package-mac.sh [version]     (no version: a test build named after Cargo's version)
# Needs a Mac with Xcode's command line tools and the aarch64-apple-darwin and x86_64-apple-darwin Rust targets.
#
# No Developer ID yet: the bundle is signed ad hoc, so the first start needs right-click > Open (or System Settings >
# Privacy & Security > Open Anyway). The updater checks this signature and the bundle id before it swaps Jello.app.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
launcher="$(dirname "$here")"
version="${1:-}"
if [ -n "$version" ] && ! [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
    echo "package-mac: version '$version' is not like 6.0.0 or 6.0.0-beta.5" >&2
    exit 1
fi
cargo_version="$(sed -n 's/^version = "\(.*\)"/\1/p' "$launcher/crates/jello-launcher/Cargo.toml" | head -1)"
name_version="${version:-$cargo_version}"
short="${name_version%%-*}" # CFBundleShortVersionString takes numbers only: 6.0.0-beta.5 -> 6.0.0
target_dir="${CARGO_TARGET_DIR:-$launcher/target}"
work="$target_dir/package-mac"
out="$here/out"
rm -rf "$work"
mkdir -p "$work" "$out"

if [ -n "$version" ]; then export JELLO_VERSION="$version"; fi
export MACOSX_DEPLOYMENT_TARGET=11.0
# no folder of the build machine in the program (later mappings win)
export CARGO_ENCODED_RUSTFLAGS="--remap-path-prefix=$HOME=home"$'\x1f'"--remap-path-prefix=$launcher=jello"
for t in aarch64-apple-darwin x86_64-apple-darwin; do
    cargo build --release --locked -p jello-launcher --target "$t" --manifest-path "$launcher/Cargo.toml"
done

app="$work/Jello.app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
lipo -create -output "$app/Contents/MacOS/jello-launcher" \
    "$target_dir/aarch64-apple-darwin/release/jello-launcher" "$target_dir/x86_64-apple-darwin/release/jello-launcher"
sed "s/@SHORT_VERSION@/$short/g" "$here/mac/Info.plist" > "$app/Contents/Info.plist"
plutil -lint "$app/Contents/Info.plist"
printf 'APPL????' > "$app/Contents/PkgInfo"

# the icon: Jello Launcher's own art (release/icons, taken from assets/icon/jello-launcher.ico)
iconset="$work/Jello.iconset"
mkdir -p "$iconset"
cp "$here/icons/jello-16.png" "$iconset/icon_16x16.png"
cp "$here/icons/jello-32.png" "$iconset/icon_16x16@2x.png"
cp "$here/icons/jello-32.png" "$iconset/icon_32x32.png"
cp "$here/icons/jello-64.png" "$iconset/icon_32x32@2x.png"
cp "$here/icons/jello-128.png" "$iconset/icon_128x128.png"
cp "$here/icons/jello-256.png" "$iconset/icon_128x128@2x.png"
cp "$here/icons/jello-256.png" "$iconset/icon_256x256.png"
iconutil -c icns -o "$app/Contents/Resources/Jello.icns" "$iconset"

# ad hoc, over the whole bundle, after lipo
codesign --force --deep --sign - "$app"
codesign --verify --deep --strict --verbose=2 "$app"
[ "$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Contents/Info.plist")" = "prod.meav.jello" ]
echo "package-mac: $(lipo -archs "$app/Contents/MacOS/jello-launcher")"
"$app/Contents/MacOS/jello-launcher" --help > /dev/null

base="jello-launcher-$name_version-macos-universal"
rm -f "$out/$base.zip" "$out/$base.dmg"
ditto -c -k --keepParent "$app" "$out/$base.zip"
stage="$work/dmg"
mkdir -p "$stage"
ditto "$app" "$stage/Jello.app"
ln -s /Applications "$stage/Applications"
# hdiutil is known to fail now and then on build machines with "Resource busy": three tries
for try in 1 2 3; do
    hdiutil create -volname Jello -srcfolder "$stage" -fs HFS+ -format UDZO -ov "$out/$base.dmg" && break
    [ "$try" = 3 ] && exit 1
    sleep 5
done

printf '%s\n' "$name_version" > "$out/VERSION"
(cd "$out" && shasum -a 256 "$base.dmg" "$base.zip" > SHA256SUMS && cat SHA256SUMS)
echo "package-mac: done, in $out"
