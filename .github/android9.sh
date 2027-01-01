#!/bin/bash
# Mac-Call kwenye Android 9: inasakinika, inakuwa app ya simu, inapokea na kupiga simu bila kuanguka.
P=tz.mac.call; F=0; n=0
ok() { if [ "$2" == "$3" ]; then echo "@@OK $1"; else echo "@@KOSA $1: [$2] badala ya [$3]"; F=1; fi; }
shot() { n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 300x -quality 55 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
B() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | python3 -c "
import re,sys,html
s=html.unescape(sys.stdin.read()); m=re.search(r'(?:text|content-desc)=\"(?:'+sys.argv[1]+r')\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',s,re.I)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')" "$1"; }
tap() { local b=""; for i in 1 2 3 4; do b=$(B "$1"); [ -n "$b" ] && break; sleep 1.5; done; if [ -z "$b" ]; then echo "@@KOSA haionekani: $1"; F=1; else adb shell input tap $b; sleep 2; fi; }
adb logcat -c; echo "SDK $(adb shell getprop ro.build.version.sdk)"
adb install -r Mac-Call.apk; ok "inasakinika" "$(adb shell pm list packages $P | tr -d '\r')" "package:$P"
for p in CALL_PHONE READ_CALL_LOG WRITE_CALL_LOG READ_CONTACTS WRITE_CONTACTS READ_PHONE_STATE READ_PHONE_NUMBERS ANSWER_PHONE_CALLS READ_SMS SEND_SMS RECORD_AUDIO; do adb shell pm grant $P android.permission.$p; done
adb shell am start -n $P/.MainActivity; sleep 7; shot mwanzo
tap "SET DEFAULT|Set default|Set as default"; sleep 3
ok "ni app ya simu" "$(adb shell settings get secure dialer_default_application | tr -d '\r')" "$P"; shot baada
adb emu gsm call 0712345678; sleep 6; shot inaita
adb shell am start -n $P/.InCallActivity >/dev/null; sleep 2; shot inaita2
adb shell input keyevent KEYCODE_CALL; sleep 4; shot imepokelewa
ok "imepokelewa" "$(adb shell dumpsys telephony.registry | grep -m1 -o 'mCallState=[0-9]' | tr -d '\r')" "mCallState=2"
adb emu gsm cancel 0712345678; sleep 4
adb shell am start -a android.intent.action.CALL -d tel:0755000111; sleep 7; shot inapiga
ok "inapiga" "$(adb shell dumpsys telephony.registry | grep -m1 -o 'mCallState=[0-9]' | tr -d '\r')" "mCallState=2"
adb shell input keyevent KEYCODE_ENDCALL; sleep 4; adb emu gsm cancel 0755000111; sleep 2
adb shell am start -n $P/.MainActivity; sleep 4; shot orodha
adb logcat -d -b crash | grep -A25 "$P" | sed 's/^/@@CRASH /' | head -60
adb logcat -d -b crash | grep -q "$P" && F=1
echo "@@MWISHO $F"; exit $F
