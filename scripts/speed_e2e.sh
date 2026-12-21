#!/bin/bash
# Feeds a synthetic GPS track to the emulator and checks the speed shown on the recording screen.
# usage: speed_e2e.sh <apk>
set -u
PKG=be.veelvoer.slope
adb install -r "$1" >/dev/null || exit 1
adb shell settings put global hide_error_dialogs 1
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>/dev/null; done
adb shell appops set $PKG android.permission.ACCESS_FINE_LOCATION allow 2>/dev/null
adb shell settings put secure location_mode 3 2>/dev/null
mkdir -p shots
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
tap_text() { ui; python3 -I - "$1" <<'PY'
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
shown_speed() { ui; python3 -I - <<'PY'
import re,xml.etree.ElementTree as ET
for n in ET.parse('/tmp/ui.xml').iter('node'):
    m=re.fullmatch(r'(\d+) km/h',n.get('content-desc',''))
    if m: print(m.group(1)); break
else: print(-1)
PY
}
LAT=46.0000; LON=7.0000
adb emu geo fix $LON $LAT 2000 >/dev/null; sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8
for k in 1 2 3; do tap_text "^Wait$" >/dev/null 2>&1; tap_text "^Start recording$" && break; sleep 3; done
sleep 4
adb exec-out screencap -p > shots/s0-recording.png
# 40 s at exactly 10 m/s (36 km/h) heading north, one fix per second
for i in $(seq 1 40); do
  LAT=$(python3 -I -c "print(46.0 + $i*10/111320)")
  adb emu geo fix $LON $LAT 2000 >/dev/null
  sleep 1
done
MOVING=$(shown_speed); echo "moving: shown=$MOVING km/h (truth 36)"
adb exec-out screencap -p > shots/s1-moving.png
# stand still for 25 s (position jitter of a few metres)
for i in $(seq 1 25); do
  J=$(python3 -I -c "print(46.0 + 40*10/111320 + ($i%2)*0.00002)")
  adb emu geo fix $LON $J 2000 >/dev/null; sleep 1
done
STILL=$(shown_speed); echo "standing: shown=$STILL km/h (truth 0)"
adb exec-out screencap -p > shots/s2-standing.png
OK=1
[ "$MOVING" -ge 31 ] && [ "$MOVING" -le 41 ] || OK=0
[ "$STILL" -le 2 ] && [ "$STILL" -ge 0 ] || OK=0
[ $OK = 1 ] && echo SPEED_OK || echo SPEED_FAILED
