#!/usr/bin/env bash
set -euo pipefail
adb root
adb wait-for-device
adb install -r candidate/foscwidgets-0.8.1.apk
adb install -r delivery/foscwidgets-0.8.2.apk
adb shell dumpsys package be.foscwidgets > package-082.txt
grep -q 'versionCode=37' package-082.txt
adb install -t -g group-test.apk
adb shell am instrument -w be.foscwidgets.badgetest/.Probe | tee group-probe.txt
grep -q 'INSTRUMENTATION_RESULT: result=OK' group-probe.txt
grep -q 'INSTRUMENTATION_RESULT: geometry=PASS:' group-probe.txt
grep -q 'INSTRUMENTATION_RESULT: mail=PASS:' group-probe.txt
APK=$(sed -n 's/^INSTRUMENTATION_RESULT: apk=//p' group-probe.txt | tr -d '\r')
LEAF=$(sed -n 's/^INSTRUMENTATION_RESULT: leaf=//p' group-probe.txt | tr -d '\r')
test -n "$APK" && test -n "$LEAF"
adb pull "$LEAF" leaf-tile.apk
adb install -g leaf-tile.apk
adb shell pm grant be.foscwidgets.tile.t0000004243 android.permission.POST_NOTIFICATIONS
adb pull "$APK" group-tile.apk
adb install -g group-tile.apk
adb shell pm grant be.foscwidgets.tile.t0000004242 android.permission.POST_NOTIFICATIONS
adb shell am start -W -n be.foscwidgets/.MainActivity
adb shell cmd notification allow_listener be.foscwidgets/be.foscwidgets.BadgeListener
sleep 3
adb shell am start -W -n be.foscwidgets.badgetest/.Notifier --es action post
sleep 4
adb shell cmd notification list | tee notification-posted.txt
if ! grep -Fq '|be.foscwidgets.tile.t0000004242|7708|' notification-posted.txt || ! grep -Fq '|be.foscwidgets.tile.t0000004243|7708|' notification-posted.txt; then
  adb shell dumpsys notification | grep -E 'be.foscwidgets|NotificationListener|enabled listeners' | tail -100 || true
  adb logcat -d -t 1500 | grep -Ei 'foscwidgets|FoscDots|Permission Denial|FATAL EXCEPTION' | tail -120 || true
  exit 1
fi
adb shell am start -W -n be.foscwidgets.badgetest/.Notifier --es action clear
sleep 4
adb shell cmd notification list | tee notification-cleared.txt
if grep -Fq '|be.foscwidgets.tile.t0000004242|7708|' notification-cleared.txt || grep -Fq '|be.foscwidgets.tile.t0000004243|7708|' notification-cleared.txt; then
  echo 'FAIL: generated tile still has badge after clearing'; exit 1
fi
grep -Fq '|be.foscwidgets.badgetest|8|' notification-cleared.txt
echo 'PASS: incoming email without native Android badge delivered to custom tile and parent group; both clear while background status remains.'
