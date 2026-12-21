#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_JAR:=$ANDROID_HOME/platforms/android-37/android.jar}"
: "${BUILD_TOOLS:=$ANDROID_HOME/build-tools/37.0.0}"
export PATH="$BUILD_TOOLS:$PATH"
test -r "$ANDROID_JAR" || { echo "Set ANDROID_JAR to the API 37 android.jar" >&2; exit 1; }
rm -rf out
mkdir -p out/{classes,gen,dex}
aapt2 compile --dir res -o out/res.zip
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java out/gen -A assets -o out/base.apk out/res.zip
find src out/gen -name '*.java' > out/files
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$ANDROID_JAR:$BUILD_TOOLS/core-lambda-stubs.jar" -d out/classes @out/files
jar cf out/orbit.jar -C out/classes .
d8 --min-api 29 --lib "$ANDROID_JAR" --output out/dex out/orbit.jar
(cd out/dex && zip -q -0 ../base.apk classes*.dex)
zipalign -f -P 16 4 out/base.apk out/aligned.apk
if [[ -z ${ORBIT_KEYSTORE:-} ]]; then
  export ORBIT_KEYSTORE="$HOME/.android/orbit-dev.p12" ORBIT_PASSWORD=android
  mkdir -p "$HOME/.android"
  if [[ ! -f "$ORBIT_KEYSTORE" ]]; then
    keytool -genkeypair -keystore "$ORBIT_KEYSTORE" -storepass:env ORBIT_PASSWORD -alias orbit -keyalg RSA -validity 3650 -dname 'CN=Orbit Local Development'
  fi
fi
apksigner sign --ks "$ORBIT_KEYSTORE" --ks-key-alias orbit --ks-pass env:ORBIT_PASSWORD --out out/Orbit.apk out/aligned.apk
apksigner verify --verbose --print-certs out/Orbit.apk
zipalign -c -P 16 4 out/Orbit.apk
sha256sum out/Orbit.apk
