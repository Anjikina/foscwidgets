#!/usr/bin/env bash
set -euo pipefail
adb root
adb wait-for-device
adb install -r candidate/foscwidgets-0.7.8.apk
adb install -t -g group-test.apk
adb shell am instrument -w be.foscwidgets.badgetest/.Probe | tee group-probe.txt
grep -q 'INSTRUMENTATION_RESULT: result=OK' group-probe.txt
APK=$(sed -n 's/^INSTRUMENTATION_RESULT: apk=//p' group-probe.txt | tr -d '\r')
test -n "$APK"
adb pull "$APK" group-tile.apk
adb install -g group-tile.apk
adb shell pm grant be.foscwidgets.tile.t0000004242 android.permission.POST_NOTIFICATIONS
adb shell am start -W -n be.foscwidgets/.MainActivity
adb shell cmd notification allow_listener be.foscwidgets/be.foscwidgets.BadgeListener
sleep 3
adb shell am start -W -n be.foscwidgets.badgetest/.Notifier --es action post
sleep 4
adb shell cmd notification list | tee notification-posted.txt
if ! grep -Fq '|be.foscwidgets.tile.t0000004242|7708|' notification-posted.txt; then
  adb shell dumpsys notification | grep -E 'be.foscwidgets|NotificationListener|enabled listeners' | tail -100 || true
  adb logcat -d -t 1500 | grep -Ei 'foscwidgets|FoscDots|Permission Denial|FATAL EXCEPTION' | tail -120 || true
  exit 1
fi
adb shell am start -W -n be.foscwidgets.badgetest/.Notifier --es action clear
sleep 4
adb shell cmd notification list | tee notification-cleared.txt
! grep -Fq '|be.foscwidgets.tile.t0000004242|7708|' notification-cleared.txt
echo 'PASS: notification delivered to generated group tile and removed after last notification cleared.'
