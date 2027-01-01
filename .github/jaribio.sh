#!/bin/bash
# Majaribio ya Mac-Contacts kwenye emulator kwa watu wa mfano.
P=tz.mac.contacts; n=0; FAIL=0
shot() { sleep "${2:-2}"; n=$((n+1)); adb exec-out screencap -p > s.png; convert s.png -resize 360x -quality 60 s.jpg; echo "@@SHOT $n-$1 $(base64 -w0 s.jpg)"; }
cq() { if [ -n "$3" ]; then adb shell "content query --uri $1 --projection $2 --where \"$3\""; else adb shell "content query --uri $1 --projection $2"; fi; }
cnt() { cq "$@" | grep -c '^Row'; }
is() { if [ "$2" == "$3" ]; then echo "@@OK $1 ($2)"; else echo "@@KOSA $1: $2, ilitakiwa $3"; FAIL=1; fi; }
B() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | python3 -c "
import re,sys,html
s=html.unescape(sys.stdin.read()); m=re.search(r'(?:text|content-desc)=\"'+sys.argv[1]+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',s)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')" "$1"; }
tap() { local b=""; for i in 1 2 3 4; do b=$(B "$1"); [ -n "$b" ] && break; sleep 1.5; done; if [ -z "$b" ]; then echo "@@KOSA haionekani: $1"; FAIL=1; else adb shell input tap $b; sleep "${2:-1.5}"; fi; }
RC=content://com.android.contacts/raw_contacts; D=content://com.android.contacts/data
adb root; sleep 3; adb wait-for-device; adb shell settings put global hide_error_dialogs 1
NUL="--bind account_type:n: --bind account_name:n:"; [ "$(adb shell getprop ro.build.version.sdk | tr -d "\r")" -lt 29 ] && NUL="--bind starred:i:0"
add() { adb shell "content insert --uri $RC $NUL" ; local r=$(cq $RC _id | tail -1 | grep -o '_id=[0-9]*' | cut -d= -f2)
  adb shell "content insert --uri $D --bind raw_contact_id:i:$r --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
  adb shell "content insert --uri $D --bind raw_contact_id:i:$r --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:'$2' --bind data2:i:2"; }
adb logcat -c; adb install -r Mac-Contacts.apk
adb shell am start -n $P/.MainActivity; shot karibu 5
for p in READ_CONTACTS WRITE_CONTACTS CALL_PHONE POST_NOTIFICATIONS; do adb shell pm grant $P android.permission.$p; done
for x in "Asha Juma:0712000001" "Baraka Mushi:0713000002" "Shemeji Duka:+255713000002" "Christina Peter:0754000003" "Daudi Ally:0765000004" "Esther Komba:0688000005" "Fatuma Said:0655000006" "Godfrey Mwita:0744000007" "Halima Omari:0622000008" "Issa Bakari:0711000009" "Juma Kassim:0717000010" "Khadija Seif:0718000011" "Lucas Mbwana:0719000012" "Mariam Hassan:0715000013" "Neema Joseph:0716000014" "Omari Salum:0714000015" "Paulo Mrema:0757000016" "Rehema Issa:0758000017" "Salma Yusuf:0759000018" "Tumaini Lema:0767000019" "Upendo Massawe:0768000020" "Victor Swai:0769000021" "Winfrida John:0682000022" "Yusuf Khamis:0683000023" "Zainabu Rashid:0684000024"; do add "${x%%:*}" "${x##*:}"; done
adb shell am force-stop $P; adb shell am start -n $P/.MainActivity; shot orodha 6
is "watu wote" "$(cnt $RC _id 'deleted=0')" 25
# mtu mpya kutoka app nyingine
adb shell "am start -n $P/.MainActivity -a android.intent.action.INSERT -t vnd.android.cursor.dir/raw_contact --es phone 0789123456 --es name 'AaaJaribio'"; shot fomu 4
tap "Kuzaliwa" 2; tap "Siku" 1; adb shell input text 28; tap "Chagua mwezi" 1; tap "Januari" 1; shot tarehe 0; tap "Sawa" 2; tap "Hifadhi" 4; shot baada 1
is "kuzaliwa bila mwaka" "$(cnt $D _id "data1='--01-28'")" 1; is "mtu mpya" "$(cnt $D _id "data1='0789123456'")" 1
adb shell am start -n $P/.MainActivity; sleep 2; tap "AaaJaribio" 3; shot mtu 1
tap "Hariri" 3; tap "Namba" 1; adb shell input text 0700111222; shot hariri 1; tap "Hifadhi" 4
is "namba ya pili" "$(cnt $D _id "data1='0700111222'")" 1; is "ya kwanza imebaki" "$(cnt $D _id "data1='0789123456'")" 1
tap "Zaidi"; tap "Futa"; tap "Futa" 4; is "amefutwa" "$(cnt $D _id "data1='0789123456'")" 0
tap "Zana" 2; shot zana 2; tap "Pipa" 2; shot pipa 1; tap "Rudisha" 4; is "amerudishwa" "$(cnt $D _id "data1='0789123456'")" 1; is "namba zote mbili" "$(cnt $D _id "data1='0700111222'")" 1
adb shell input keyevent BACK; sleep 1; tap "Unganisha wanaojirudia" 3; shot wanaojirudia 1; tap "Unganisha" 4
is "wameunganishwa (watu 25 kutoka kadi 26)" "$(cnt content://com.android.contacts/contacts _id)" 25
adb shell input keyevent BACK; sleep 1; tap "Hamisha zote kwenda Google" 2; shot hamisha 1; adb shell input keyevent BACK; sleep 1
# akaunti ya mfano ya Google, kisha hamisha wote
adb shell am force-stop $P; F=/data/data/$P/shared_prefs/mac_contacts.xml; adb exec-out cat $F > p.xml
python3 - <<'Y'
s=open('p.xml').read()
s=s if '<map' in s else "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>"
s=s.replace('<map />','<map></map>'); open('p.xml','w').write(s.replace('</map>','<string name="acc">mfano@gmail.com&#10;com.google</string></map>'))
Y
adb push p.xml /data/local/tmp/p.xml >/dev/null; U=$(adb shell stat -c %u:%g /data/data/$P | tr -d '\r'); adb shell "mkdir -p /data/data/$P/shared_prefs; cat /data/local/tmp/p.xml > $F; chown -R $U /data/data/$P/shared_prefs; restorecon -R /data/data/$P/shared_prefs"
adb shell am start -n $P/.MainActivity; sleep 4; tap "Zana" 2; tap "Hamisha zote kwenda Google" 2; tap "Hamisha wote[^\"]*" 2; shot thibitisha 0; tap "Hamisha" 12; shot baada-hamisha 0
is "wako Google" "$(cnt $RC _id "deleted=0 AND account_type='com.google'")" 25
is "waliobaki simu tu" "$(cnt $RC _id "deleted=0 AND account_type IS NULL")" 0
is "namba hazijapotea" "$(cnt $D _id "mimetype='vnd.android.cursor.item/phone_v2'")" 27
adb shell input keyevent BACK; sleep 1; shot zana-google 1
tap "Kadi yangu" 2; shot kadi 1; adb shell input keyevent BACK; sleep 1; adb shell input swipe 500 1500 500 700 300; sleep 1; tap "Mipangilio" 2; shot mipangilio 1; adb shell input keyevent BACK
tap "Biashara" 2; shot biashara 1; tap "Lebo" 2; shot lebo 1
adb shell cmd uimode night yes; adb shell am force-stop $P; adb shell am start -n $P/.MainActivity; shot giza 5
tap "Christina Peter" 3; shot mtu-giza 1
I=$(cq content://com.android.contacts/contacts _id | head -1 | grep -o "_id=[0-9]*" | cut -d= -f2); adb shell am start -a android.intent.action.EDIT -d content://com.android.contacts/contacts/$I -t vnd.android.cursor.item/contact -p $P; shot hariri-kutoka-app 4
# kukata picha (crop)
convert -size 600x400 xc:red \( -size 600x400 xc:green \) +append \( -size 600x400 xc:blue -size 600x400 xc:yellow +append \) -append c.jpg; adb push c.jpg /data/local/tmp/c.jpg >/dev/null; Q=/data/data/$P/cache; U=$(adb shell stat -c %u:%g /data/data/$P | tr -d '\r')
adb shell "mkdir -p $Q; cat /data/local/tmp/c.jpg > $Q/jaribio.jpg; chown -R $U $Q; restorecon -R $Q"
crop() { adb shell am start -n $P/.CropActivity -d file://$Q/jaribio.jpg "$@" >/dev/null; sleep 3; }
size() { adb shell "cat $Q/crop-*.jpg" > o.jpg; identify -format '%wx%h' o.jpg; }
crop; tap "Mraba" 1; shot kata-mraba 0; tap "Kata" 2; is "picha imekatwa mraba" "$(size)" 800x800
crop; tap "Zungusha" 1; shot kata-zungusha 0; tap "Picha nzima" 2; is "picha imezungushwa" "$(size)" 800x1200
crop; shot kata-huru 0; tap "Kata" 2; is "crop huanza huru (picha nzima)" "$(size)" 1200x800
crop --ef aspect 0.45; tap "Kata" 2; is "crop ya ukuta huanza huru" "$(size)" 1200x800
adb logcat -d -b crash | grep -A25 "$P" | sed 's/^/@@CRASH /' | head -60
adb logcat -d -b crash | grep -q "$P" && FAIL=1
echo "@@MWISHO $FAIL"; exit $FAIL
