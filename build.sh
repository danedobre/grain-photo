#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/sdk}"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"
rm -rf build && mkdir -p build/gen build/classes build/dex apk
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$AJ" --manifest app/src/main/AndroidManifest.xml --java build/gen --min-sdk-version 26 --target-sdk-version 34 --version-code 1 --version-name 1.0 build/res.zip
find app/src/main/java build/gen -name '*.java' > build/sources.txt
javac -source 17 -target 17 -classpath "$AJ" -d build/classes @build/sources.txt
"$BT/d8" --lib "$AJ" --min-api 26 --output build/dex $(find build/classes -name '*.class')
cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f grain-release.jks ]; then
  keytool -genkeypair -keystore grain-release.jks -alias grain -keyalg RSA -keysize 2048 -validity 10000 -storepass grainphoto -keypass grainphoto -dname "CN=Dane Dobre, O=Grain, C=AU" >/dev/null
fi
"$BT/apksigner" sign --ks grain-release.jks --ks-pass pass:grainphoto --key-pass pass:grainphoto --out apk/grain-1.0.apk build/aligned.apk
"$BT/apksigner" verify --verbose apk/grain-1.0.apk
ls -lh apk/grain-1.0.apk
