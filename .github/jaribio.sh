#!/bin/bash
C=tz.mac.call; M=tz.mac.sms; n=0
shot() { sleep "${2:-2}"; n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 400x -quality 62 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
hali() { echo "@@HALI $1 | folda: $(adb shell 'ls /sdcard/Recordings/Mac-Call 2>/dev/null' | tr -d '\r' | tr '\n' ' ') | siri: $(adb shell "ls -s /data/data/$C/no_backup/rec 2>/dev/null" | tr -d '\r' | tr '\n' ' ')"; }
adb root; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1
adb install -r -g sms.apk; adb install -r -g call.apk
adb shell cmd role add-role-holder android.app.role.DIALER $C
adb shell am start -W $M >/dev/null 2>&1; sleep 4; adb shell am force-stop $M
adb shell am start -W -n $C/.MainActivity >/dev/null; sleep 4; adb shell am force-stop $C
weka() { P=$1; F=$2; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r'); adb push $F /data/local/tmp/ >/dev/null; adb shell "mkdir -p /data/data/$P/shared_prefs; cp /data/local/tmp/$F /data/data/$P/shared_prefs/; chown $U:$U /data/data/$P/shared_prefs /data/data/$P/shared_prefs/$F; restorecon -R /data/data/$P"; }
X="<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>"
echo "$X<boolean name=\"rec_auto\" value=\"true\"/></map>" > mac_call.xml; weka $C mac_call.xml
echo "$X<string name=\"user\">mfano</string><string name=\"pass\">x</string></map>" > relay_prefs.xml; weka $M relay_prefs.xml
piga() { adb emu gsm call $1 >/dev/null; sleep 4; adb emu gsm accept $1 >/dev/null; adb shell input keyevent KEYCODE_CALL; sleep 14; adb emu gsm cancel $1 >/dev/null; sleep 5; }
adb logcat -c
piga 0700000001; hali "1 ofisi imezimwa (folda ya simu)"
adb shell am force-stop $M; adb shell am force-stop $C
echo "$X<boolean name=\"on\" value=\"true\"/><string name=\"dev\">jaribio01</string></map>" > office_prefs.xml; weka $M office_prefs.xml
adb shell am start-foreground-service -n $M/.RelayService >/dev/null 2>&1; sleep 5
piga 0700000002; hali "2 ofisi imewashwa, seva haipo"
adb shell am start -W -n $C/.MainActivity --es page recordings >/dev/null; shot programu 3
ffmpeg -v error -f lavfi -i "sine=frequency=440:sample_rate=44100:duration=3900" -ac 1 -c:a aac -b:a 96k ndefu.m4a; ls -l ndefu.m4a
D=/data/data/$C/no_backup/rec; U=$(adb shell stat -c %u /data/data/$C | tr -d '\r'); L=MacCall_Asha_Mfano_20261227_090000.m4a
adb push ndefu.m4a /data/local/tmp/$L >/dev/null; adb shell "cp /data/local/tmp/$L $D/; chown $U:$U $D/$L; restorecon -R $D"; hali "ndefu imewekwa"
python3 .github/seva.py > seva.log 2>&1 & 
sleep 75; hali "3 seva imerudi"
piga 0700000003; sleep 40; hali "4 simu mpya ikiwa na mtandao"
cat seva.log
for f in up_*; do echo "@@SRV faili $f $(ffprobe -v error -show_entries format=duration -of csv=p=0 $f)s makosa: $(ffmpeg -v error -i $f -f null - 2>&1 | wc -l)"; done
adb shell am force-stop $C; adb shell am start -W -n $C/.MainActivity >/dev/null; sleep 3; adb shell input tap 1010 220; shot menyu 2
adb logcat -d -b crash | grep -A14 "tz.mac" | sed "s/^/@@CRASH /" | head -60
adb shell pidof $C $M | sed 's/^/@@PID /'
kill %1
