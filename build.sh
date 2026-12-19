#!/usr/bin/env bash
# Manual aapt2/d8 build (Gradle/AGP cannot fetch through this network's proxy).
# Produces a signed APK + AAB identical in structure to a Gradle release build.
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/scratch/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-$HOME/Android/sdk}"
BT="$SDK/build-tools/34.0.0"
AJ="$SDK/platforms/android-34/android.jar"
VERSION_CODE=5
VERSION_NAME=1.1.2
rm -rf build && mkdir -p build/gen build/classes build/dex apk
"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
# aapt2 standalone needs package= (Gradle injects it from namespace)
sed 's/<manifest /<manifest package="com.danedobre.grain" /' app/src/main/AndroidManifest.xml > build/AndroidManifest.xml
"$BT/aapt2" link -o build/unsigned.apk -I "$AJ" \
  --manifest build/AndroidManifest.xml --java build/gen \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME \
  build/res.zip
find app/src/main/java build/gen -name '*.java' > build/sources.txt
javac -source 17 -target 17 -classpath "$AJ" -d build/classes @build/sources.txt
"$BT/d8" --lib "$AJ" --min-api 26 --output build/dex $(find build/classes -name '*.class')
# classes.dex MUST be at APK root
cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
if [ ! -f grain-release.jks ]; then
  keytool -genkeypair -keystore grain-release.jks -alias grain -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass grainphoto -keypass grainphoto \
    -dname "CN=Dane Dobre, O=Grain, C=AU" >/dev/null
fi
"$BT/apksigner" sign --ks grain-release.jks --ks-pass pass:grainphoto --key-pass pass:grainphoto \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false \
  --out apk/grain-1.0.apk build/aligned.apk
"$BT/apksigner" verify --verbose apk/grain-1.0.apk
"$BT/zipalign" -c -v 4 apk/grain-1.0.apk | tail -3
ls -lh apk/grain-1.0.apk

# --- AAB (Play bundle) ---
rm -rf build/aab && mkdir -p build/aab/base/dex build/aab/base/manifest
"$BT/aapt2" link --proto-format -o build/proto.apk -I "$AJ" \
  --manifest build/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME \
  build/res.zip
cd build/aab/base && unzip -q ../../proto.apk && cd ../../..
mv build/aab/base/AndroidManifest.xml build/aab/base/manifest/AndroidManifest.xml
cp build/dex/classes.dex build/aab/base/dex/classes.dex
cd build/aab/base && zip -q -D -r ../../base-module.zip dex manifest res resources.pb && cd ../../..
export JAVA_HOME="${JAVA_HOME:-$HOME/scratch/jdk-17.0.21.1+2}"; export PATH="$JAVA_HOME/bin:$PATH"
if [ ! -f /tmp/bundletool.jar ]; then curl -sL -o /tmp/bundletool.jar https://github.com/google/bundletool/releases/download/1.17.2/bundletool-all-1.17.2.jar; fi
java -jar /tmp/bundletool.jar build-bundle --modules=build/base-module.zip --output=apk/grain-1.0.aab --overwrite
jarsigner -keystore grain-release.jks -storepass grainphoto -keypass grainphoto apk/grain-1.0.aab grain >/dev/null
java -jar /tmp/bundletool.jar validate --bundle apk/grain-1.0.aab && echo "AAB validate PASS"
ls -lh apk/grain-1.0.aab
