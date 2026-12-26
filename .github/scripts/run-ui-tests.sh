#!/usr/bin/env bash
# Installs the app and the UI tests on the running emulator, runs the test
# classes given as arguments (all of them when there are none), and collects
# results and pictures in ./ui-results.
set -uo pipefail

out=ui-results
pkg=com.worlon.htmlviewer.uitest
rm -rf "$out"; mkdir -p "$out"

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
# Shown, so that a test sees when the app itself stops or hangs.
adb shell settings put global hide_error_dialogs 0
adb shell settings put secure show_ime_with_hard_keyboard 1
# Android's one-time explanation of full screen would lie over the first page that is scrolled.
adb shell settings put secure immersive_mode_confirmations confirmed

adb install -r -t app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r -t uitest/build/outputs/apk/debug/uitest-debug.apk || exit 1

sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
if [ "$sdk" -ge 30 ]; then
  adb shell appops set $pkg MANAGE_EXTERNAL_STORAGE allow
else
  adb shell pm grant $pkg android.permission.READ_EXTERNAL_STORAGE
  adb shell pm grant $pkg android.permission.WRITE_EXTERNAL_STORAGE
fi
# A freshly started phone is busy with itself for a while. Tests start once it has calmed down.
for _ in $(seq 20); do
  load=$(adb shell cat /proc/loadavg | cut -d' ' -f1 | cut -d. -f1)
  [ "${load:-9}" -lt 4 ] && break
  sleep 6
done
adb logcat -G 16M || true
adb logcat -c || true

filter=()
if [ $# -gt 0 ]; then
  list=$(printf ",$pkg.%s" "$@")
  filter=(-e class "${list:1}")
fi
bad=0
for i in 1 2 3 4 5; do
  adb logcat -c || true
  adb shell am instrument -w -r -e timeout_msec 240000 "${filter[@]}" \
    $pkg/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' > "$out/instrument.txt"
  if grep -q "^OK (" "$out/instrument.txt"; then echo "ROUND $i pass"; continue; fi
  bad=1; echo "ROUND $i FAIL"; tail -n 40 "$out/instrument.txt" | cut -c1-1200
  adb shell ls -la "/sdcard/Android/data/$pkg/files/shots" || true
  adb shell cat /proc/meminfo | head -3
  adb logcat -d -v time > "$out/logcat-all.txt"
  grep -nE "AndroidRuntime|ActivityManager|ActivityTaskManager|lowmemorykiller|lmkd|F/DEBUG|libc    |Zygote|WindowManager|CoreBackPreview|htmlviewer|nexuslauncher" "$out/logcat-all.txt" | cut -c1-330 | sed 's/^/LC /' | tail -n 1200
done

adb logcat -d -v time '*:E' | tail -n 4000 > "$out/logcat-errors.txt"
adb logcat -d -v time > "$out/logcat-all.txt"
adb shell ls -la --time-style=full-iso "/sdcard/Android/data/$pkg/files/shots" || true
if ! grep -q "^OK (" "$out/instrument.txt"; then
  adb shell cat /proc/meminfo | head -5
  grep -nE "AndroidRuntime|ActivityManager|ActivityTaskManager|lowmemorykiller|lmkd|DEBUG  |libc    |Zygote|WindowManager|BackNav|htmlviewer|nexuslauncher" "$out/logcat-all.txt" | grep -vE "uitest.*(Uia|Query)" | cut -c1-330 | sed 's/^/LC /' | tail -n 1500
fi
adb pull "/sdcard/Android/data/$pkg/files/shots" "$out/shots" > /dev/null || true

python3 -I .github/scripts/ui-results.py "$out/instrument.txt" "$out/results.md"
status=$?
[ -n "${GITHUB_STEP_SUMMARY:-}" ] && cat "$out/results.md" >> "$GITHUB_STEP_SUMMARY"
cat "$out/results.md"
exit $bad
