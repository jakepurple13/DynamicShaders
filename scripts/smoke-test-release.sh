#!/usr/bin/env bash
# Installs the minified (R8) sample release build on a connected device, starts it on each
# renderer and fails if the app crashes. Proves the library's consumer keep rules work and that
# libdynamic_shaders.so loads and binds its JNI methods in a shrunk app.
#
# Usage: scripts/smoke-test-release.sh [adb serial]
set -euo pipefail

APK=sample/androidApp/build/outputs/apk/release/androidApp-release.apk
PKG=com.programmersbox.dynamicshaders.sample
ADB=(adb)
if [[ $# -gt 0 ]]; then ADB=(adb -s "$1"); fi

[[ -f "$APK" ]] || { echo "Build it first: ./gradlew :sample:androidApp:assembleRelease"; exit 1; }
"${ADB[@]}" install -r "$APK" >/dev/null

for backend in Auto OpenGL RuntimeEffect; do
    "${ADB[@]}" logcat -c
    "${ADB[@]}" shell am force-stop "$PKG"
    "${ADB[@]}" shell am start -W -n "$PKG/.MainActivity" -e backend "$backend" >/dev/null
    sleep 6
    if ! "${ADB[@]}" shell pidof "$PKG" >/dev/null; then
        echo "FAIL: app died with backend=$backend"
        "${ADB[@]}" logcat -d -b crash
        exit 1
    fi
    if "${ADB[@]}" logcat -d | grep -E "UnsatisfiedLinkError|NoSuchMethodError|FATAL EXCEPTION"; then
        echo "FAIL: native or R8 error with backend=$backend"
        exit 1
    fi
    echo "OK: backend=$backend"
done
"${ADB[@]}" shell am force-stop "$PKG"
