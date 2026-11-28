#!/usr/bin/env bash
set -euo pipefail

PROJ_DIR="$(cd "$(dirname "$0")" && pwd)"
BUILD_DIR="$PROJ_DIR/build"
JAVA_HOME="$HOME/.local/jdk17"
BUILD_TOOLS="$HOME/.local/android-sdk/build-tools/34.0.0"
ANDROID_JAR="$HOME/.local/android-sdk/platforms/android-34/android.jar"
ADB="$HOME/.local/platform-tools/adb"

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$BUILD_TOOLS:$PATH"

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/compiled_res" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex"

echo "=== [1/5] Compiling resources with aapt2 ==="
"$BUILD_TOOLS/aapt2" compile --dir "$PROJ_DIR/res" -o "$BUILD_DIR/compiled_res/res.zip"
"$BUILD_TOOLS/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest "$PROJ_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  -o "$BUILD_DIR/unaligned.apk" \
  "$BUILD_DIR/compiled_res/res.zip"

echo "=== [2/5] Compiling Java sources with javac ==="
find "$PROJ_DIR/src" "$BUILD_DIR/gen" -name "*.java" > "$BUILD_DIR/sources.txt"
"$JAVA_HOME/bin/javac" \
  --release 11 \
  -cp "$ANDROID_JAR" \
  -d "$BUILD_DIR/classes" \
  @"$BUILD_DIR/sources.txt"

echo "=== [3/5] Converting bytecode to DEX with d8 ==="
find "$BUILD_DIR/classes" -name "*.class" > "$BUILD_DIR/classes.txt"
"$BUILD_TOOLS/d8" \
  --lib "$ANDROID_JAR" \
  --min-api 26 \
  --output "$BUILD_DIR/dex" \
  $(cat "$BUILD_DIR/classes.txt")

echo "=== [4/5] Packaging, aligning, and signing APK ==="
cp "$BUILD_DIR/unaligned.apk" "$BUILD_DIR/packaged.apk"
(cd "$BUILD_DIR/dex" && "$JAVA_HOME/bin/jar" -uf "$BUILD_DIR/packaged.apk" classes.dex)

"$BUILD_TOOLS/zipalign" -f 4 "$BUILD_DIR/packaged.apk" "$BUILD_DIR/aligned.apk"

KEYSTORE="$PROJ_DIR/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair \
    -keystore "$KEYSTORE" \
    -storepass android \
    -keypass android \
    -alias androiddebugkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=KotTV,OU=MiBox,O=KotTV,L=PL,ST=PL,C=PL"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$PROJ_DIR/KotTV-Launcher.apk" \
  "$BUILD_DIR/aligned.apk"

ls -lh "$PROJ_DIR/KotTV-Launcher.apk"
echo "=== [5/5] Build succeeded! ==="
