#!/bin/bash
# Runs on an emulator: the app itself, its socket, and the root helper against a virtual PCMK 3 HE.
set -x
OUT=$PWD/out; PKG=end2120.halleffect.bridge
shot() { sleep 1.5; adb exec-out screencap -p > "$OUT/$1.png"; }
tap() { # by visible text
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull -q /sdcard/ui.xml /tmp/ui.xml
  P=$(python3 - "$1" <<'P'
import re,sys
s=open('/tmp/ui.xml',encoding='utf-8').read()
m=[re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n) for n in re.findall(r'<node[^>]*>',s) if f'text="{sys.argv[1]}"' in n]
if m: a=list(map(int,m[0].groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)
P
); [ -n "$P" ] && adb shell input tap $P; }
adb install -r $OUT/app-debug.apk; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell am start -W -n $PKG/.app.MainActivity; shot 1-stopped
tap 開始; shot 2-started
adb forward tcp:47320 tcp:47320
python3 - <<'P' &
import socket,time
s=socket.create_connection(('127.0.0.1',47320)); s.sendall(b'HELLO 1 0123456789abcdef0123456789abcdef Test\nACTIVE 1\n'); s.settimeout(2)
end=time.time()+30; b=b''
while time.time()<end:
    try: d=s.recv(4096)
    except socket.timeout: continue
    if not d: break
    b+=d
print('CLIENT SAW',sorted(set(b.decode().split('\n'))))
P
sleep 2; shot 3-request
sleep 6; tap 許可; shot 4-allowed
adb shell input swipe 500 1800 500 500 300; shot 5-lower
adb shell cmd statusbar expand-notifications; shot 6-notification; adb shell cmd statusbar collapse
wait
adb logcat -d | grep -E "HallEffectBridge|AndroidRuntime" | tail -60 > "$OUT/logcat.txt"
tap 停止; shot 7-stopped
adb root; sleep 4; adb wait-for-device
adb shell 'ls -lZ /dev/uhid /dev/hidraw*; zcat /proc/config.gz | grep -E "UHID|HIDRAW"' > "$OUT/kernel.txt" 2>&1
adb push /tmp/test.zip /data/local/tmp/test.zip
adb shell 'echo 26=2222 > /data/local/tmp/travel; (CLASSPATH=/data/local/tmp/test.zip app_process /system/bin end2120.halleffect.proto.UhidKeyboard /data/local/tmp/travel > /data/local/tmp/uhid.log 2>&1 &) ; sleep 5; cat /data/local/tmp/uhid.log; ls -l /dev/hidraw*' > "$OUT/uhid.txt" 2>&1
APK=$(adb shell pm path $PKG | tr -d '\r' | sed 's/package://')
adb shell "CLASSPATH=/data/local/tmp/test.zip app_process /system/bin end2120.halleffect.proto.PipeCheck sh -c 'CLASSPATH=$APK exec app_process /system/bin end2120.halleffect.bridge.RawHid'" > "$OUT/pipe.txt" 2>&1
cat "$OUT"/{kernel,uhid,pipe}.txt
true
