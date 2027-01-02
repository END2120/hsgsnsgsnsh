#!/bin/bash
set -euo pipefail
mkdir -p out shots
NDK=${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}}
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android34-clang" -static -O2 -o out/su ci/su.c

# 「機能」画面の切り替えを確かめるための、中身のないアプリ
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
JAR=$(ls -d "$ANDROID_HOME"/platforms/android-[0-9]* | sort -V | tail -1)/android.jar
keytool -genkeypair -keystore out/stub.jks -storepass stubstub -alias s -keyalg RSA -validity 999 -dname CN=stub 2>/dev/null
for p in com.samsung.android.app.tips com.samsung.android.app.spage; do
  cat > out/AndroidManifest.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$p" android:versionCode="1">
<uses-sdk android:minSdkVersion="34" android:targetSdkVersion="36"/><application android:hasCode="false" android:label="stub"/></manifest>
X
  "$BT/aapt2" link -I "$JAR" --manifest out/AndroidManifest.xml -o "out/$p.apk"
  "$BT/apksigner" sign --ks out/stub.jks --ks-pass pass:stubstub "out/$p.apk"
done
ls -la out
