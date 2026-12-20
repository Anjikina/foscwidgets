#!/usr/bin/env bash
set -euo pipefail
adb shell getprop ro.build.version.release
adb install recovery/0.7.8/original-0.7.7.apk
adb shell dumpsys package be.foscwidgets | grep -m1 'versionCode='
adb shell am start -W -n be.foscwidgets/.MainActivity
adb shell am force-stop be.foscwidgets
adb logcat -c
if ! adb install -r candidate/foscwidgets-0.7.8.apk; then
  adb logcat -d -t 1000 | grep -Ei 'PackageManager|PackageInstaller|PackageParser|dex2oat|apksig|failure|install_failed' | tail -150 || true
  exit 1
fi
adb shell dumpsys package be.foscwidgets | grep -m1 'versionCode=33'
adb shell am start -W -n be.foscwidgets/.MainActivity
sleep 3
adb shell pidof be.foscwidgets
adb logcat -d -t 600 | grep -A20 -B3 'FATAL EXCEPTION' && exit 1 || true
