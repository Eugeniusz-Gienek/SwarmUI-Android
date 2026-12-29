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
# A tidy clock and battery for the pictures
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }
demo enter; demo clock -e hhmm 2130; demo notifications -e visible false; demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e fully true; demo network -e mobile hide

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
echo "PICTURE $api-release.png $(base64 -w0 pictures/release.png)"
[ "$found" = yes ] || failed "The release build doesn't get to SwarmUI's fields"
echo "The release build has SwarmUI's fields"

# What's written survives when Android closes the app in the background, and doesn't get into the storage for that
place() { adb shell uiautomator dump /sdcard/window.xml > /dev/null 2>&1; adb shell cat /sdcard/window.xml | tr '>' '\n' | grep "$1" | grep -o 'bounds="[^"]*"' | head -n 1 | grep -o '[0-9]*' | tr '\n' ' '; }
read -r left top right bottom <<< "$(place 'What should it look like')"
adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
sleep 1
adb shell input text "zebrafinches"
sleep 1
adb shell input keyevent 3
sleep 3
before=$(adb shell pidof $app)
adb shell am kill $app
sleep 2
[ "$before" != "$(adb shell pidof $app)" ] || echo "::warning::Android didn't close the app"
adb root > /dev/null 2>&1; sleep 2; adb wait-for-device
adb shell "ls /data/data/$app/shared_prefs" || failed "Can't look into the app's storage"
if adb shell "grep -rl zebrafinches /data/data/$app /sdcard/Android/data/$app 2> /dev/null" | grep -q .; then failed "The prompt is in the storage"; fi
adb shell am start -W -n $app/.MainActivity | grep Status
found=""
for try in $(seq 1 30); do
    sleep 1
    [ -n "$(place zebrafinches)" ] && found=yes && break
done
[ "$found" = yes ] || { adb exec-out screencap -p > pictures/release.png; failed "The prompt is lost when Android closes the app in the background"; }
echo "The prompt is still there after Android has closed the app, and it isn't in the storage"

# A root CA that's installed in Android itself is trusted as well, without choosing its file in the app
hash=$(openssl x509 -subject_hash_old -noout -in ~/server/ca.pem)
added=/data/misc/user/0/cacerts-added
adb push ~/server/ca.pem /data/local/tmp/ca.pem > /dev/null
adb shell "mkdir -p $added && cp /data/local/tmp/ca.pem $added/$hash.0 && chmod 755 $added && chmod 644 $added/$hash.0 && chown -R system:system $added && restorecon -R $added"
adb shell pm clear $app > /dev/null
[ "$api" -lt 33 ] || adb shell pm grant $app android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $app/.MainActivity | grep Status
for try in $(seq 1 20); do sleep 1; [ -n "$(place 'Where is your SwarmUI')" ] && break; done
adb shell input text "10.0.2.2:8443"
adb shell input keyevent 66
found=""
for try in $(seq 1 30); do
    sleep 1
    [ -n "$(place 'The server asks for a password')" ] && found=yes && break
done
[ "$found" = yes ] || { adb exec-out screencap -p > pictures/release.png; echo "PICTURE $api-release.png $(base64 -w0 pictures/release.png)"; failed "A root CA from Android's settings isn't trusted"; }
echo "A root CA from Android's settings is trusted"

adb shell monkey -p $app -s 7 --throttle 120 --pct-syskeys 0 --pct-anyevent 0 --pct-appswitch 0 600 | tail -n 3
if adb logcat -d -v time AndroidRuntime:E '*:S' | grep -q "Process: $app"; then failed "The release build crashes"; fi
exit 0
