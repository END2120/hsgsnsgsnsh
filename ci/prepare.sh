#!/bin/bash
set -euo pipefail
mkdir -p out/stub shots
NDK=${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}}
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android34-clang" -static -O2 -o out/su ci/su.c

# 挙動の決まったテスト用アプリ。同じコードをパッケージ名だけ変えて作る
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
JAR="$ANDROID_HOME/platforms/android-36/android.jar"
javac -nowarn -source 17 -target 17 -cp "$JAR" -d out/stub ci/stub/Main.java
"$BT/d8" --lib "$JAR" --min-api 34 --output out/stub $(find out/stub -name '*.class')
for p in ci.unneeded ci.excluded ci.recent ci.stop ci.stoprecent ci.front ci.player com.samsung.android.app.tips com.samsung.android.app.spage; do
  cat > out/stub/AndroidManifest.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$p" android:versionCode="1">
<uses-sdk android:minSdkVersion="34" android:targetSdkVersion="36"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/><uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE"/><uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
<application android:label="$p"><activity android:name="stub.Main" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
<service android:name="stub.Main\$Keep" android:foregroundServiceType="specialUse"/></application></manifest>
X
  "$BT/aapt2" link -I "$JAR" --manifest out/stub/AndroidManifest.xml -o "out/stub/$p.apk"
  (cd out/stub && zip -q0 "$p.apk" classes.dex)
  python3 ci/sign.py "out/stub/$p.apk" "out/$p.apk" out/k.pem out/c.pem
done
ls -la out
