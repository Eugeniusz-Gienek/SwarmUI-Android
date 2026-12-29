#!/bin/bash
# Runs the tests on the phone that's connected and brings back the screenshots they take
set -u
app=io.github.eugeniusz_gienek.swarmui
runner=$app.test/androidx.test.runner.AndroidJUnitRunner
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system time_12_24 24
adb logcat -G 8M
mkdir -p pictures
./gradlew --no-daemon installDebug installDebugAndroidTest || exit 1
[ "$api" -lt 33 ] || adb shell pm grant $app android.permission.POST_NOTIFICATIONS

pictures() {
    adb pull /sdcard/Android/data/$app/files/pictures/. pictures/ > /dev/null 2>&1
    # The log can be read from everywhere, the pictures of a run can't
    for picture in pictures/*.webp; do [ -f "$picture" ] && echo "PICTURE $api-$(basename "$picture") $(base64 -w0 "$picture")"; done
}
errors() {
    echo "::group::Errors on the phone"; adb logcat -d -v time AndroidRuntime:E SwarmTest:V SwarmUI:V TestRunner:E System.err:W StrictMode:W '*:S' | tail -n 300; echo "::endgroup::"
}
failed() {
    errors
    pictures
    echo "::group::SwarmUI's log"; tail -n 60 ~/server/swarm.log; tail -n 20 ~/server/comfy.log; echo "::endgroup::"
    echo "::error::$1"
    exit 1
}
ca=$(base64 -w0 ~/server/ca.pem)
adb logcat -c
adb shell am instrument -w -r -e ca "$ca" $runner | tee result.txt | grep -vE '^INSTRUMENTATION_STATUS(_CODE)?:'
grep -q '^OK (' result.txt || failed "The tests on the phone don't work"
errors
pictures

# The release build is a shrunk one, so something could be missing there and only there
adb uninstall $app > /dev/null
adb install app/build/outputs/apk/release/app-release.apk || exit 1
adb logcat -c
adb shell am start -W -n $app/.MainActivity | grep Status
for try in $(seq 1 20); do
    sleep 1
    adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1
    adb shell cat /sdcard/window.xml | grep -q "Where is your SwarmUI" && found=yes && break
done
[ "${found:-}" = yes ] || failed "The release build doesn't start"
adb shell input text "http://10.0.2.2:7801"
adb shell input keyevent 66
found=""
for try in $(seq 1 40); do
    sleep 1
    adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1
    adb shell cat /sdcard/window.xml | grep -q "Core Parameters" && found=yes && break
done
adb exec-out screencap -p > pictures/release.png
[ "$found" = yes ] || failed "The release build doesn't get to SwarmUI's fields"
echo "The release build has SwarmUI's fields"
adb shell monkey -p $app -s 7 --throttle 120 --pct-syskeys 0 --pct-anyevent 0 --pct-appswitch 0 600 | tail -n 3
if adb logcat -d -v time AndroidRuntime:E '*:S' | grep -q "Process: $app"; then failed "The release build crashes"; fi
exit 0
