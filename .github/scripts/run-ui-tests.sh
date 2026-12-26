#!/usr/bin/env bash
set -u
p=com.worlon.htmlviewer; mkdir -p ui-results/shots
adb wait-for-device
adb install -r -t app/build/outputs/apk/debug/app-debug.apk || exit 1
look() { echo "BK $1:"; adb shell "run-as $p sh -c 'ls -R files 2>&1; cat files/datastore/settings.preferences_pb 2>&1 | od -c | head -4; cat files/drafts/marker 2>&1'" | sed 's/^/BK   /'; }
adb shell am start -W -n $p/.MainActivity; sleep 4; adb shell am force-stop $p
adb shell "run-as $p mkdir -p files/datastore files/drafts"
printf '\x0a\x0f\x0a\x05theme\x12\x06\x2a\x04dark' > /tmp/pb; adb push /tmp/pb /data/local/tmp/pb; adb shell chmod 644 /data/local/tmp/pb
adb shell "run-as $p sh -c 'cat /data/local/tmp/pb > files/datastore/settings.preferences_pb; echo marker > files/drafts/marker'"
look before
adb shell bmgr enable true; adb shell bmgr list transports
adb shell bmgr transport com.android.localtransport/.LocalTransport
# A stopped app is never backed up.
adb shell am start -W -n $p/.MainActivity; sleep 4; adb shell input keyevent HOME; sleep 2
adb shell bmgr backupnow $p | sed 's/^/BK now /'
adb shell am force-stop $p; adb shell pm clear $p; look cleared
adb shell bmgr list sets | sed 's/^/BK sets /'
adb shell bmgr restore 1 $p | sed 's/^/BK restore /'; sleep 5
look after
adb shell am start -W -n $p/.MainActivity; sleep 5; adb exec-out screencap -p > ui-results/shots/dbg-bk.png
adb logcat -d | grep -iE "backup|restore" | grep -i "$p\|FullBackup\|PFTBT" | tail -20 | sed 's/^/BK log /'
adb shell run-as $p cat files/datastore/settings.preferences_pb | grep -q dark && echo "BK RESULT settings came back" || echo "BK RESULT settings lost"
