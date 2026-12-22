#!/bin/bash
# A signed release APK of this checkout, built on Linux without the maintainer's PC: the binaries git does not carry (QEMU,
# Turnip, iOS 27's engine and the rooted mode's helpers, the setup's helper VM) come out of the official release's APK.
#   ANDROID_HOME=<sdk> bash tools/build-from-release.sh [official.apk]
# iOS 27's engine is the exception: it is this checkout's own, so run tools/build-engine.sh first.
# Without an APK it downloads the release of this checkout's versionName. The SDK needs platforms;android-36,
# ndk;29.0.13846066 and cmake;3.22.1. The audio helper, the display and camera helpers and the network script
# must have the SHA-256 this checkout records, so a release of another version is refused.
#
# The APK is signed with the key ~/.android/asoft-ios-release.properties (or $ASOFT_SIGNING) names; the first run makes one.
# Keep it: Android updates an installed app only from an APK with the same key, and removing the app removes its iOS. The
# official app has another key, so it has to be removed before this one is installed.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
MAIN=$ROOT/app/src/main
VERSION=$(sed -n "s/^ *versionName '\(.*\)'/\1/p" "$ROOT/app/build.gradle")
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

ENGINE=$ROOT/app/src/oneios/jniLibs/arm64-v8a/libxnuhost.so
[ -f "$ENGINE" ] || { echo "build-from-release: no engine: run tools/build-engine.sh first" >&2; exit 1; }

APK=${1:-}
if [ -z "$APK" ]; then
    APK=$WORK/official.apk
    curl -fL --retry 3 -o "$APK" \
        "https://github.com/alpersamur3/asoft-ios-android/releases/download/v$VERSION/ASoftware-iOS-Android-$VERSION.apk"
fi
unzip -q "$APK" 'lib/arm64-v8a/*' 'assets/*' -d "$WORK/apk"
LIB=$WORK/apk/lib/arm64-v8a
ASSETS=$WORK/apk/assets

# every binary is checked before anything in the checkout changes
want() { python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))[sys.argv[2]]["sha256"])' "$MAIN/assets/hosted/runtime.json" "$1"; }
pinned() { sed -n "s#^check \"\$SRC/$1\" \([0-9a-f]\{64\}\)\$#\1#p" "$ROOT/pull-rooted-runtime.sh"; }
check() {
    local got
    got=$(sha256sum "$1" | cut -d' ' -f1)
    if [ -z "$2" ] || [ "$got" != "$2" ]; then
        echo "build-from-release: ${1##*/} is $got, this checkout ($VERSION) records '${2:-nothing}'" >&2
        exit 1
    fi
}
check "$ENGINE" "$(want engine)"
check "$LIB/liboneiosaudio.so" "$(want audio_helper)"
for f in liboneiosdisplay.so liboneios-display.so liboneioscamera.so; do check "$LIB/$f" "$(pinned "jniLibs/arm64-v8a/$f")"; done
for f in oneios-display.dex oneios-net.sh; do check "$ASSETS/rooted-runtime/$f" "$(pinned "assets/rooted-runtime/$f")"; done

J16=$MAIN/jniLibs/arm64-v8a
J26=$MAIN/jniLibs26/arm64-v8a
J27=$ROOT/app/src/oneios/jniLibs/arm64-v8a
R27=$ROOT/app/src/oneios/assets/rooted-runtime
mkdir -p "$J16" "$J26" "$J27" "$R27"
for f in "$LIB"/*.so; do
    n=${f##*/}
    case $n in
        librender.so|libgpucheck.so|libunpack.so|libxhscreen.so|libconscrypt_jni.so) ;;   # made by this build
        libxnuhost.so) ;;                                                                 # tools/build-engine.sh
        liboneios*.so) cp "$f" "$J27/" ;;
        libqemu26.so|lib_libvulkan*.so) cp "$f" "$J26/" ;;
        *) cp "$f" "$J16/" ;;
    esac
done
cp "$ASSETS"/rooted-runtime/* "$R27/"
mkdir -p "$MAIN/assets"
for d in helper xnu setup; do cp -r "$ASSETS/$d" "$MAIN/assets/"; done
# what this repository holds itself comes from the checkout, not from the release (pull-setup.sh)
mkdir -p "$MAIN/assets/setup/phone/jobs"
cp "$ROOT"/setup/phone/*.sh "$ROOT"/setup/phone/*.py "$MAIN/assets/setup/phone/"
cp "$ROOT"/setup/phone/jobs/*.sh "$MAIN/assets/setup/phone/jobs/"
cp "$ROOT/setup/hosted27.json" "$MAIN/assets/setup/"

SIGNING=${ASOFT_SIGNING:-$HOME/.android/asoft-ios-release.properties}
if [ ! -f "$SIGNING" ]; then
    mkdir -p "$(dirname "$SIGNING")"
    STORE=$(cd "$(dirname "$SIGNING")" && pwd)/asoft-ios-own.p12
    [ ! -e "$STORE" ] || { echo "build-from-release: $STORE is there but $SIGNING is not; put the properties file back" >&2; exit 1; }
    PASS=$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')
    (umask 077
     keytool -genkeypair -storetype PKCS12 -keystore "$STORE" -storepass "$PASS" -alias own -keyalg RSA -keysize 3072 \
         -validity 10000 -dname "CN=ASoftware iOS own build"
     printf 'storeFile=%s\nstorePassword=%s\nkeyAlias=own\nkeyPassword=%s\n' "$STORE" "$PASS" "$PASS" > "$SIGNING")
    echo "made a signing key: $STORE (keep it and $SIGNING)"
fi

cd "$ROOT"
# gradle.properties names the maintainer's Java folder on Windows
JAVA=${JAVA_HOME:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
ASOFT_SIGNING=$SIGNING bash ./gradlew --console=plain "-Dorg.gradle.java.home=$JAVA" assembleRelease
ls -l app/build/outputs/apk/release/app-release.apk
