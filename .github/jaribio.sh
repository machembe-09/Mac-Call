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
adb shell am start -S -n $P/.SettingsActivity >/dev/null; shot kuu 3
page folders
setp homeSearch=2 homeShadow=true dots=1 drawerStyle=1 drawerPct=80 drawerColor=2 drawerDark=95 drawerTop=true drawerTabs=true
home_; shot home-search-chini 1
adb shell input swipe $(at 50 50) $(at 50 15) 200; shot orodha-nyeupe 3
tapon Kazi; shot kichupo-kazi 2
setp homeSearch=0 drawerStyle=2 drawerColor=1 drawerDark=80 drawerBar=2 drawerFolders=true drawerTop=false drawerRows=4 drawerTabs=false
home_; adb shell input swipe $(at 50 50) $(at 50 15) 200; shot kurasa-pembeni 3
adb shell input tap $(at 15 13); shot folda-ndani 2; adb shell input keyevent BACK; sleep 1
adb shell input swipe $(at 85 50) $(at 15 50) 300; shot kurasa-ya-pili 2
tapon "Tafuta app"; shot tafuta-chini 3
setp gDouble=7 "gDoubleApp=com.android.settings/com.android.settings.Settings#0" folderFull=0 folderScroll=1 folderCols=2 folderIcon=2 dockMax=6 dockMatch=true cols=5
home_; adb shell input draganddrop $(at 10 44) $(at 30 45) 2500; adb shell input keyevent BACK; shot gridi-5 2
adb shell input swipe $(at 85 77) $(at 85 77) 30; sleep 0.05; shot baada-gusa 1
setp rotate=true; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; home_ 6; shot landscape 1
adb shell settings put system user_rotation 0; sleep 3; shot rudi-wima 1
setp statusBar=false navClear=false noAnim=true; home_; shot bila-bar 1
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
