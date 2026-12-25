#!/bin/bash
# Hufungua Mac Home kwenye emulator, hupiga picha za skrini na kutafuta crash.
P=tz.mac.home
n=0
shot() { sleep "${2:-2}"; n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 400x -quality 62 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
alive() { adb logcat -d -b crash | grep -A14 "$P" | sed "s/^/@@CRASH $1 /" | head -60; }
adb install -r Mac-Home.apk
adb shell settings put global window_animation_scale 1
adb shell cmd package set-home-activity $P/.HomeActivity
adb logcat -c
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
echo "@@SIZE $W $H"
at() { echo $((W*$1/100)) $((H*$2/100)); }
adb shell input keyevent HOME
# gusa kitu chenye maandishi fulani
B() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | python3 -c "
import re,sys
s=sys.stdin.read(); m=re.search(r'(?:text|content-desc)=\"'+re.escape(sys.argv[1])+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',s)
print(*map(int,m.groups()) if m else '')" "$1"; }
tapon() { set -- $(B "$1"); echo "@@CRASH bounds $*"; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
sleep 12
for i in 1 2 3; do adb shell input swipe $(at 85 50) $(at 15 50) 300; sleep 1; done; shot mwisho-hakuna-maktaba 1
adb shell am start -n $P/.SettingsActivity; shot mipangilio 4
R=$(B "Ukubwa wa ikoni"); echo "@@CRASH slider $R"; set -- $R
adb shell input swipe $(($1+($3-$1)*62/100)) $((($2+$4)/2)) $(($1+($3-$1)*28/100)) $((($2+$4)/2)) 900; shot mstari 2
adb shell input keyevent HOME; shot home-ndogo 4
adb shell am start -n $P/.SettingsActivity; sleep 3
tapon "Kiswahili  ›"; shot chagua-lugha 2
tapon English; shot settings-en 3
adb shell input swipe $(at 50 80) $(at 50 20) 400; shot settings-en2 2
adb shell input keyevent HOME; sleep 3
adb shell input swipe $(at 20 50) $(at 85 50) 300; shot today-en 2
adb shell input keyevent HOME; sleep 2
adb shell input swipe $(at 14 38) $(at 14 38) 900; shot menu-en 2
adb shell input keyevent BACK; sleep 1
adb shell input swipe $(at 80 77) $(at 80 77) 900; shot edit-en 2
adb shell input tap $(at 12 8); shot widget-en 4
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
