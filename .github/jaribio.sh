#!/bin/bash
P=tz.mac.home
adb install -r Mac-Home.apk
adb shell cmd package set-home-activity $P/.HomeActivity
adb shell input keyevent HOME; sleep 12
adb logcat -c
adb shell input swipe 216 1200 918 1200 300; sleep 3
adb shell input swipe 216 1700 918 1700 500; sleep 3
adb exec-out screencap -p > s.png; convert s.png -resize 400x -quality 62 s.jpg; echo "@@SHOT 1-x $(base64 -w0 s.jpg)"
adb logcat -d | grep -E "MACP|AndroidRuntime|START u0" | sed 's/^/@@CRASH /'
