#!/bin/bash
# Galaxy S26のOne UI 9と同じ世代のAndroidで確認する。イメージ名は変わりうるので一覧から探す。
set -uo pipefail
SM=$(ls -d "$ANDROID_HOME"/cmdline-tools/*/bin/sdkmanager | sort -V | tail -1); BIN=$(dirname "$SM")
"$SM" --list 2>/dev/null | grep -oE "system-images;android-3[7-9][^ |]*" | sort -u | tee shots/images.txt
IMG=$(grep -E "android-37[^;]*;google_apis(_ps16k)?;x86_64$" shots/images.txt | grep -v ext | sort | head -1)
[ -n "$IMG" ] || { echo "Android 17のイメージがありません"; exit 1; }
echo "使用: $IMG"
yes | "$SM" --install "$IMG" emulator platform-tools >/dev/null
echo no | "$BIN/avdmanager" create avd -f -n a17 -k "$IMG" -d pixel_7 >/dev/null
CFG=$(find "$HOME" /root -path "*a17.avd/config.ini" 2>/dev/null | head -1); echo "hw.ramSize=4096M" >> "$CFG"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
"$ANDROID_HOME/emulator/emulator" -avd a17 -memory 4096 $EMULATOR_OPTIONS > shots/emulator.log 2>&1 &
adb wait-for-device
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell getprop ro.build.version.release; sleep 15
python3 -u ci/device_test.py; RC=$?
adb emu kill || true
exit $RC
