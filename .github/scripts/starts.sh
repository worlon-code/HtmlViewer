#!/usr/bin/env bash
P=com.worlon.htmlviewer; U=$P.uitest
adb root >/dev/null; sleep 3; adb wait-for-device
adb shell settings put global window_animation_scale 0
adb install -r -t app/build/outputs/apk/debug/app-debug.apk; adb install -r -t uitest/build/outputs/apk/debug/uitest-debug.apk
adb shell appops set $U MANAGE_EXTERNAL_STORAGE allow
for i in $(seq 40); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done
adb logcat -G 16M; adb logcat -c
( last=0; while sleep 2; do n=$(adb logcat -d -s HANG:E | grep -c "HANG "); [ "$n" -gt "$last" ] || continue; last=$n
  echo "=== STUCK $n"; adb logcat -b main,system,events,crash -d -v time | grep -vE "chatty|audio|UiDevice|UiObject|By  " | grep -E "$P|HANG|killUid|MANAGE_EXTERNAL|Force stop|START u0|ANR|Waited|Killing|Start proc|died|am_kill|am_proc" | cut -c1-240 | tail -45
  pid=$(adb shell pidof $P | tr -d '\r'); echo "pid ${pid:-none}"
  [ -n "$pid" ] && adb shell debuggerd -b $pid | tr -d '\r' | sed -n '/sysTid='"$pid"'/,/^$/p' | cut -c1-170 | head -45
  [ -n "$pid" ] && { adb shell kill -3 $pid; sleep 2; f=$(adb shell ls -t /data/anr | tr -d '\r' | head -1); adb shell cat /data/anr/$f | grep -A40 '^"main"' | cut -c1-170 | head -45; }
  adb shell dumpsys activity activities | grep -E "$P" | cut -c1-200 | head -10
done ) & W=$!
adb shell am instrument -w -r -e class $U.StartTest#$1 $U/androidx.test.runner.AndroidJUnitRunner | grep "STATUS_CODE\|Error" 
kill $W; adb logcat -d -s HANG:E HANGEND:E RESULT:E | cut -c1-200
