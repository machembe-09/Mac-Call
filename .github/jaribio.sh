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
# sogeza mstari wenye jina fulani hadi asilimia fulani ya urefu wake
slide() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; set -- "$1" "$2" $(adb exec-out cat /sdcard/u.xml | python3 -c "
import re,sys
for t in re.findall(r'<node [^>]*>',sys.stdin.read()):
    if 'SeekBar' in t and 'content-desc=\"'+sys.argv[1]+'\"' in t: print(*re.findall(r'\d+',re.search(r'bounds=\"([^\"]*)\"',t)[1]))" "$1"); echo "@@CRASH slide $*"
  adb shell input tap $(($3+($5-$3)*$2/100)) $((($4+$6)/2)); sleep 1; }
open_() { adb shell am start -S -n $P/.SettingsActivity --es page "$1"; sleep 4; }
open_ main; shot kuu 1
tapon Dock; shot dock 2
slide "Ukubwa wa ikoni" 18
tapon "Majina ya app"; sleep 1
slide "Mviringo wa kona" 35
slide "Uzito wa kioo" 75
shot dock-baada 1
open_ list; shot list 1
slide "Ukubwa wa ikoni" 85
slide "Nafasi kati ya mistari" 80
shot list-baada 1
open_ home; shot home-set 1
adb shell input keyevent HOME; shot home 4
adb shell input swipe $(at 50 65) $(at 50 25) 200; shot drawer 3
adb shell input keyevent BACK; sleep 1
open_ dock; tapon "Onyesha dock"; sleep 1; adb shell input keyevent HOME; shot bila-dock 4
adb shell input draganddrop $(at 14 40) $(at 88 85) 2000; shot buruta-bila-dock 2
open_ dock; for i in 1 2; do adb shell input swipe $(at 50 80) $(at 50 20) 300; done; sleep 1; shot dock-mwisho 1
tapon "Rudisha ya mwanzo"; adb shell input keyevent HOME; shot dock-imerudi 4
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
