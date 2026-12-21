#!/bin/bash
# End-to-end test of the in-app updater on a running emulator.
# usage: update_e2e.sh <old-apk> <expected-new-version>
set -u
OLD="$1"; WANT="$2"; PKG=be.veelvoer.slope
adb install -r "$OLD" >/dev/null || { echo "install old failed"; exit 1; }
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
adb shell settings put global hide_error_dialogs 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
echo "installed: $(adb shell dumpsys package $PKG | grep -m1 versionName)"
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 8
tap_text() { # tap first node whose text matches $1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  python3 -I - "$1" <<'PY'
import re,sys,subprocess,xml.etree.ElementTree as ET
t=sys.argv[1]
for n in ET.parse('/tmp/ui.xml').iter('node'):
    for v in (n.get('text',''),n.get('content-desc','')):
        if v and re.search(t,v):
            a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds')))
            subprocess.run(['adb','shell','input','tap',str((a+c)//2),str((b+d)//2)]); print('tapped',v); sys.exit(0)
sys.exit(1)
PY
}
mkdir -p shots
adb exec-out screencap -p > shots/u1-home.png
# the daily auto check ran on launch; open Settings to be sure and use "Check now"
tap_text "^Settings$" || { echo "no settings button"; exit 2; }; sleep 3
tap_text "^Check now$"; sleep 8
adb exec-out screencap -p > shots/u2-settings-available.png
tap_text "^Update now$" || { echo "no Update now button"; adb exec-out screencap -p > shots/u2b-fail.png; exit 3; }
for i in $(seq 1 40); do sleep 3; adb shell dumpsys package $PKG | grep -q "versionName=${WANT#v}" && break; adb exec-out screencap -p > shots/u3-progress.png; done
adb exec-out screencap -p > shots/u4-after.png
GOT=$(adb shell dumpsys package $PKG | grep -m1 versionName | tr -d ' \r')
echo "after: $GOT (want versionName=${WANT#v})"
[ "$GOT" = "versionName=${WANT#v}" ] && echo UPDATE_OK || { echo UPDATE_FAILED; exit 4; }
