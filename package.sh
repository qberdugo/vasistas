#!/bin/sh
# Packages build/vasistas.jar as a macOS app that carries its own
# trimmed Java runtime, so nothing else needs installing:
#   build/package/Vasistas.app
#   build/package/Vasistas-VERSION.dmg (the app and a link to Applications)
# Run ./build.sh first. Needs macOS and a JDK 21 or newer with jlink and
# jpackage: set JAVA_HOME, or have them on the PATH. The app runs on the
# processor of that JDK (arm64 or x86_64). It is signed ad hoc only, so a
# copy downloaded from the internet must be allowed once (see README.md).
# RAC_VERSION sets the version (default below; macOS wants it to start at 1).
set -eu
cd "$(dirname "$0")"

bin=${JAVA_HOME:+$JAVA_HOME/bin/}
version=${RAC_VERSION:-1.0.0}
name=Vasistas
out=build/package
work=$out/work
app=$out/$name.app
dmg=$out/$name-$version.dmg

if [ "$(uname -s)" != Darwin ]; then
    echo "package.sh: builds the macOS app; elsewhere, run the jar with Java 21 or newer (see README.md)" >&2
    exit 1
fi
if [ ! -f build/vasistas.jar ]; then
    echo "package.sh: build/vasistas.jar is missing; run ./build.sh first" >&2
    exit 1
fi

rm -rf "$out"
mkdir -p "$work/input" "$work/dmg"
cp build/vasistas.jar "$work/input/"

"${bin}java" -Djava.awt.headless=true -cp build/vasistas.jar net.noumezon.rac.AppIcon "$work/AppIcon.iconset"
iconutil -c icns -o "$work/AppIcon.icns" "$work/AppIcon.iconset"

# jdeps finds these modules for this jar and for HP's viewer jars alike.
"${bin}jlink" --add-modules java.base,java.desktop,java.prefs --strip-debug --no-man-pages --no-header-files \
    --compress zip-6 --output "$work/runtime"

"${bin}jpackage" --type app-image --dest "$out" --name "$name" --app-version "$version" \
    --input "$work/input" --main-jar vasistas.jar --main-class net.noumezon.rac.Main \
    --runtime-image "$work/runtime" --icon "$work/AppIcon.icns" \
    --description "Remote console and virtual media for the HP MicroServer Gen7 Remote Access Card" \
    --copyright "Copyright (c) 2026 Quentin Berdugo. MIT License." --vendor "Quentin Berdugo" \
    --mac-package-identifier net.noumezon.rac --mac-app-category public.app-category.utilities

# macOS asks before an app reaches the local network, with this reason.
plutil -insert NSLocalNetworkUsageDescription -string \
    "Vasistas connects to the Remote Access Card of your server on your network." \
    "$app/Contents/Info.plist"
codesign --force --deep --sign - "$app"
codesign --verify --deep --strict "$app"

ditto "$app" "$work/dmg/$name.app"
ln -s /Applications "$work/dmg/Applications"
hdiutil create -quiet -volname "$name" -srcfolder "$work/dmg" -ov -format UDZO "$dmg"
rm -rf "$work"

echo "Packaged $app"
echo "and $dmg"
