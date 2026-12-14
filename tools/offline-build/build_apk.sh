#!/bin/bash
# Offline APK build without the Android Gradle Plugin.
# Needs (Ubuntu): aapt apksigner zipalign dalvik-exchange android-sdk-platform-23, plus a JDK and Gradle.
# Needs libs/android-all.jar (Robolectric android-all, from Maven Central) to compile against newer Android APIs.
# Usage: KEYSTORE=path/to.jks KS_PASS=... ./build_apk.sh
set -e
cd "$(dirname "$0")"
ROOT=../..
GRADLE=${GRADLE:-gradle}
VERSION_CODE=$(grep -oP 'versionCode = \K[0-9]+' $ROOT/app/build.gradle.kts)
VERSION_NAME=$(grep -oP 'versionName = "\K[^"]+' $ROOT/app/build.gradle.kts)
if [ ! -f libs/android-all.jar ]; then
  mkdir -p libs
  curl -fL -o libs/android-all.jar https://repo.maven.apache.org/maven2/org/robolectric/android-all/15-robolectric-14663667-2/android-all-15-robolectric-14663667-2.jar
fi
$GRADLE -q --no-daemon jar runtimeJars
rm -rf out && mkdir -p out/std
(cd out/std && unzip -qo ../../build/rt/kotlin-stdlib-*.jar -x 'META-INF/*' && zip -qr ../stdlib.jar .)
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex build/libs/BudgetApp.jar out/stdlib.jar
sed -e "s#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">#<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"pk.shakeel.budget\" android:versionCode=\"$VERSION_CODE\" android:versionName=\"$VERSION_NAME\">\n  <uses-sdk android:minSdkVersion=\"26\" android:targetSdkVersion=\"34\"/>#" \
  $ROOT/app/src/main/AndroidManifest.xml > out/AndroidManifest.xml
aapt package -f -M out/AndroidManifest.xml -S $ROOT/app/src/main/res -I /usr/lib/android-sdk/platforms/android-23/android.jar -F out/unsigned.apk
(cd out && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 out/unsigned.apk out/aligned.apk
KEYSTORE=${KEYSTORE:-keystore/budget.jks}
KS_PASS=${KS_PASS:-budgetapp}
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" -alias budget -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Muhammad Shakeel, O=Budget App, C=PK"
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:$KS_PASS --key-pass pass:$KS_PASS --ks-key-alias budget --out out/BudgetApp-$VERSION_NAME.apk out/aligned.apk
apksigner verify out/BudgetApp-$VERSION_NAME.apk && ls -la out/BudgetApp-$VERSION_NAME.apk
