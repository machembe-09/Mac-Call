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
sleep 12
adb shell input swipe $(at 20 50) $(at 85 50) 300; shot leo-a 1
adb shell input swipe $(at 50 80) $(at 50 30) 400; shot leo-chini 2
adb shell input keyevent HOME; sleep 2
adb shell input draganddrop $(at 14 38) $(at 38 40) 2500; shot folda-mpya 2
adb shell input keyevent BACK; sleep 1; shot baada 1
adb shell input tap $(at 38 38); shot folda 2
adb shell input keyevent BACK; sleep 1
adb shell input swipe $(at 80 77) $(at 80 77) 900; shot hariri 2
adb shell input tap $(at 12 8); shot widget 4
adb shell input tap $(at 60 53); shot widget-imewekwa 5
adb shell input keyevent BACK; sleep 1; adb shell input keyevent HOME; sleep 2
adb shell input swipe $(at 85 50) $(at 15 50) 300; shot ukurasa-wa-pili 2
adb shell input keyevent HOME; sleep 2
adb shell input swipe $(at 50 65) $(at 50 25) 200; sleep 2
adb shell input swipe $(at 50 40) $(at 50 80) 300; shot drawer-imefungwa 2
adb shell am force-stop $P; adb shell input keyevent HOME; shot baada-ya-kuwasha 8
alive mwisho
adb shell pidof $P | sed 's/^/@@PID /'
