#!/bin/bash
# Hufungua Mac Home kwenye emulator, hupiga picha za skrini na kutafuta crash.
P=tz.mac.home
n=0
shot() { sleep "${2:-2}"; n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 400x -quality 62 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
alive() { adb logcat -d -b crash | grep -A14 "$P" | sed "s/^/@@CRASH $1 /" | head -60; }
adb root; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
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
F=/data/data/$P/shared_prefs/mac_home.xml
setp() { adb shell cmd package set-home-activity com.google.android.apps.nexuslauncher/.NexusLauncherActivity >/dev/null; adb shell input keyevent HOME; sleep 1; adb shell am force-stop $P; sleep 1; adb exec-out cat $F > p.xml; python3 .github/prefs.py p.xml "$@"; adb push p.xml /data/local/tmp/p.xml >/dev/null; adb shell "cat /data/local/tmp/p.xml > $F"; adb shell cmd package set-home-activity $P/.HomeActivity >/dev/null; }
home_() { adb shell input keyevent HOME; sleep "${1:-5}"; }
page() { adb shell am start -S -n $P/.SettingsActivity --es page "$1" >/dev/null; shot "$1" 3; for i in $(seq 1 ${2:-0}); do adb shell input swipe $(at 50 85) $(at 50 40) 300; shot "$1-$i" 1; done; }
sleep 3
setp drawerTabs=true drawerTop=true drawerFolders=true lang=1 drawerCols=4 drawerRows=4 drawerStyle=2 appSpeed=60
home_; adb shell input swipe $(at 50 50) $(at 50 15) 200; sleep 1; shot a 0; shot b 2
adb shell input swipe $(at 20 60) $(at 85 60) 300; shot vuta-kulia 0
adb shell input swipe $(at 85 60) $(at 15 60) 300; shot vuta-kushoto 0
adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky frames:|50th|90th" | sed 's/^/@@CRASH /'
adb shell input swipe $(at 50 60) $(at 50 60) 900; shot menyu 2; adb shell input keyevent BACK; sleep 1
adb shell input swipe $(at 50 13) $(at 20 13) 250; shot vichupo 0
adb shell input tap $(at 50 13); shot kichupo 2
adb shell input swipe $(at 50 45) $(at 50 75) 300; shot imefungwa 2
page list 1
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
