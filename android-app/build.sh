#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
platform="${ANDROID_PLATFORM_JAR:-$sdk/platforms/android-35/android.jar}"
tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.1}"
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
test -f "$platform"
test -x "$tools/aapt2"
mkdir -p out
work="$(mktemp -d "$PWD/out/build.XXXXXX")"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{classes,dex,tests}
javac --release 17 -d "$work/tests" src/com/epaper/photoframe/Frame.java src/com/epaper/photoframe/PhotoTone.java tests/FrameTest.java
java -ea -cp "$work/tests" com.epaper.photoframe.FrameTest
mapfile -d '' sources < <(find src -name '*.java' -print0)
javac --release 17 -cp "$platform" -d "$work/classes" "${sources[@]}"
jar --create --file "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 33 --lib "$platform" --output "$work/dex" "$work/classes.jar"
"$tools/aapt2" link -I "$platform" --manifest AndroidManifest.xml -o "$work/unsigned.apk"
(cd "$work/dex" && zip -q "$work/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
keystore="${APP_KEYSTORE:-$PWD/out/debug.jks}"
if [[ ! -f "$keystore" ]]; then
    keytool -genkeypair -keystore "$keystore" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug"
fi
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --out "$work/epaper-photo-frame-debug.apk" "$work/aligned.apk"
"$tools/apksigner" verify --verbose "$work/epaper-photo-frame-debug.apk"
mv "$work/epaper-photo-frame-debug.apk" out/
(cd out && sha256sum epaper-photo-frame-debug.apk > SHA256SUMS && sha256sum -c SHA256SUMS)
