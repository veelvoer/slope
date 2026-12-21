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
# Feed positions from the WALL CLOCK so true speed is exactly 10 m/s (36 km/h) no matter how slow adb is.
cat > /tmp/feed.py <<'PY'
import subprocess,time,sys
lon,lat0=7.0,46.0
def fix(lat): subprocess.run(['adb','emu','geo','fix',str(lon),str(lat),'2000'],capture_output=True)
mode=sys.argv[1]; dur=float(sys.argv[2])
t0=time.time(); next_t=t0
while True:
    now=time.time(); t=now-t0
    if t>dur: break
    lat = lat0 + 10*t/111320 if mode=='move' else lat0 + 400/111320 + (0.00002 if int(t)%2 else 0)
    fix(lat); next_t+=1.0; time.sleep(max(0,next_t-time.time()))
PY
python3 -I /tmp/feed.py move 70 &
FEED=$!
sleep 35   # emulator's own Doppler needs ~12 s to ramp; filter settles after that
READS=""; for k in 1 2 3 4 5; do READS="$READS $(shown_speed)"; done
wait $FEED
echo "moving reads (km/h):$READS  (truth 36)"
adb exec-out screencap -p > shots/s1-moving.png
python3 -I /tmp/feed.py still 25 &
FEED=$!; sleep 22
STILL=$(shown_speed); echo "standing: shown=$STILL km/h (truth 0)"
wait $FEED
adb exec-out screencap -p > shots/s2-standing.png
adb logcat -d -s SlopeSpeed:D | tail -60 > shots/speed-log.txt
MOVING=$(echo $READS | tr ' ' '\n' | sort -n | sed -n 3p)  # median
OK=1
[ "$MOVING" -ge 30 ] && [ "$MOVING" -le 42 ] || OK=0
[ "$STILL" -le 3 ] && [ "$STILL" -ge 0 ] || OK=0
[ $OK = 1 ] && echo SPEED_OK || echo SPEED_FAILED
