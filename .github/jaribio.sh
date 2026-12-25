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
shot home 12
adb shell input swipe $(at 50 65) $(at 50 25) 200; shot drawer 3
adb shell input keyevent BACK; sleep 1
adb shell input swipe $(at 50 40) $(at 50 70) 200; shot search 3
adb shell input text "2*36"; shot search-calc 2
adb shell input keyevent BACK; sleep 1; adb shell input keyevent HOME; sleep 1
adb shell input swipe $(at 20 50) $(at 85 50) 200; shot leo 2
adb shell input keyevent HOME; sleep 2
for i in 1 2 3 4; do adb shell input swipe $(at 85 50) $(at 15 50) 200; sleep 1; done; shot maktaba 2
adb shell input keyevent HOME; sleep 2
adb shell input swipe $(at 14 45) $(at 14 45) 900; shot menyu 2
adb shell input keyevent BACK; sleep 1
# buruta ikoni ya kwanza juu ya ya pili: folda
adb shell input draganddrop $(at 14 44) $(at 38 43) 2500; shot buruta 2
adb shell input keyevent BACK; sleep 1
adb shell input tap $(at 38 43); shot folda 2
adb shell input keyevent HOME; sleep 1
adb shell am start -n $P/.SettingsActivity; shot mipangilio 3
adb shell am start -S -n $P/.SettingsActivity --es page themes; shot mandhari 4
adb shell input tap $(at 20 27); sleep 9
adb shell input keyevent HOME; shot home-machembe 5
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
