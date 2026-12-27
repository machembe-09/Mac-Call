#!/bin/bash
C=tz.mac.call; M=tz.mac.sms; n=0
shot() { sleep "${2:-2}"; n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 400x -quality 62 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
adb root; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb install -r -g sms.apk; adb install -r -g call.apk
adb shell cmd role add-role-holder android.app.role.DIALER $C; adb shell cmd role get-role-holders android.app.role.DIALER | sed 's/^/@@ROLE /'
adb shell am start -W -n $M/.RelayActivity >/dev/null; sleep 4; adb shell am start -W $M >/dev/null 2>&1; adb shell am force-stop $M
U=$(adb shell stat -c %u /data/data/$M | tr -d '\r')
cat > callers.json <<J
[{"ph":"0700000001","n":"Baraka Mfano","debt":45000,"since":"2026-12-12"},{"ph":"+255700000002","n":"Asha Mfano","debt":0,"since":null},{"ph":"0700 000 003","n":"Neema Mfano wa Mac-POS","debt":1250000,"since":"2026-11-03"}]
J
echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"user\">mfano</string><string name=\"pass\">x</string></map>" > relay_prefs.xml
adb push callers.json /data/local/tmp/ >/dev/null; adb push relay_prefs.xml /data/local/tmp/ >/dev/null
adb shell "mkdir -p /data/data/$M/files /data/data/$M/shared_prefs; cp /data/local/tmp/callers.json /data/data/$M/files/; cp /data/local/tmp/relay_prefs.xml /data/data/$M/shared_prefs/; chown $U:$U /data/data/$M/files /data/data/$M/files/callers.json /data/data/$M/shared_prefs /data/data/$M/shared_prefs/relay_prefs.xml; restorecon -R /data/data/$M"
adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s:; content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Neema Dukani'; content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:1 --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:0700000003"
adb shell am start -W -n $C/.MainActivity >/dev/null; shot mwanzo 5
adb logcat -c
piga() { adb emu gsm call "$1" >/dev/null; sleep 4; adb shell am start -n $C/.InCallActivity >/dev/null 2>&1; shot "$2" 4; }
kata() { adb emu gsm cancel "$1" >/dev/null; sleep 4; }
adb emu gsm call +255700000001 >/dev/null; shot arifa 5; adb shell am start -n $C/.InCallActivity >/dev/null 2>&1; shot deni 4
adb emu gsm accept +255700000001 >/dev/null; adb shell input keyevent KEYCODE_CALL; shot imepokelewa 3; kata +255700000001
piga 0700000002 hadaiwi; kata 0700000002
piga 0700000003 yupo-kwenye-phonebook; kata 0700000003
piga 0700000009 hajulikani; kata 0700000009
adb shell am force-stop $C; adb shell am start -W -n $C/.MainActivity >/dev/null; shot orodha 5
adb shell cmd statusbar expand-notifications; shot missed 3; adb shell cmd statusbar collapse
adb shell am start -W -n $M/.RelayActivity >/dev/null 2>&1; shot macsms 4; adb shell input swipe 500 1800 500 500 300; shot macsms2 2
adb logcat -d -b crash | grep -A14 "tz.mac" | sed "s/^/@@CRASH /" | head -60
adb shell pidof $C | sed 's/^/@@PID /'
