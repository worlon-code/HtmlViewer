#!/usr/bin/env bash
# starts.sh <clear|stop|calm> <times>: starts the app again and again and looks for a start that never shows the app
P=com.worlon.htmlviewer; mode=$1; n=$2; bad=0
adb root >/dev/null; sleep 3; adb wait-for-device
adb shell settings put secure immersive_mode_confirmations confirmed
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
for i in $(seq 40); do l=$(adb shell cat /proc/loadavg | cut -d. -f1); [ "${l:-9}" -lt 4 ] && break; sleep 4; done
adb logcat -G 8M
for i in $(seq $n); do
  adb logcat -c
  adb shell "am force-stop $P"
  if [ $mode != stop ]; then
    adb shell "pm clear $P" >/dev/null
    [ $mode = calm ] && sleep 3
    adb shell "appops set $P MANAGE_EXTERNAL_STORAGE allow"
  fi
  adb shell "am start -n $P/.MainActivity -a android.intent.action.MAIN -c android.intent.category.LAUNCHER" >/dev/null
  ok=
  for k in $(seq 40); do
    adb logcat -d -s ActivityTaskManager:I | grep -q "Displayed $P" && { ok=1; break; }
    sleep 0.4
  done
  if [ -n "$ok" ]; then echo -n "."; else
    bad=$((bad+1)); echo; echo "== start $i never showed the app"
    adb logcat -d -v time | grep -E "$P|killUid|MANAGE_EXTERNAL|Force stopping|isn't responding|ANR" | cut -c1-230 | tail -40
    pid=$(adb shell pidof $P | tr -d '\r'); echo "pid now: ${pid:-none}"
    [ -n "$pid" ] && adb shell debuggerd -b $pid | grep -A25 '"main"\|sysTid='"$pid" | cut -c1-160 | head -40
    adb shell dumpsys activity activities | grep -E "$P" | cut -c1-200 | head -12
  fi
done
echo; echo "RESULT $mode: $bad of $n starts never showed the app"
