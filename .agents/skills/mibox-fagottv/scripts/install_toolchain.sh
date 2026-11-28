#!/usr/bin/env bash
# ==============================================================================
# Installs the zero-Gradle Android build toolchain + ADB into ~/.local/
# Expected by kottv-launcher/build_and_install.sh & setup_mibox_from_scratch.sh
# Requires: curl, tar, python3 (uses stdlib zipfile — no unzip binary required)
# ==============================================================================
set -euo pipefail

LOCAL_DIR="$HOME/.local"
JDK_DIR="$LOCAL_DIR/jdk17"
SDK_DIR="$LOCAL_DIR/android-sdk"
PT_DIR="$LOCAL_DIR/platform-tools"

mkdir -p "$LOCAL_DIR" "$SDK_DIR/build-tools" "$SDK_DIR/platforms"

# 1. Android Platform-Tools (adb)
if [ ! -x "$PT_DIR/adb" ]; then
  echo "=== [1/4] Installing Android platform-tools (adb) ==="
  curl -fL "https://dl.google.com/android/repository/platform-tools-latest-linux.zip" -o /tmp/platform-tools.zip
  python3 -c "import zipfile; zipfile.ZipFile('/tmp/platform-tools.zip').extractall('$LOCAL_DIR')"
  chmod +x "$PT_DIR/adb" "$PT_DIR/fastboot" 2>/dev/null || true
  rm -f /tmp/platform-tools.zip
else
  echo "=== [1/4] platform-tools already installed ==="
fi

# 2. Temurin JDK 17
if [ ! -x "$JDK_DIR/bin/javac" ]; then
  echo "=== [2/4] Installing Adoptium Temurin JDK 17 ==="
  mkdir -p "$JDK_DIR"
  curl -fL "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse" -o /tmp/jdk17.tar.gz
  tar -xzf /tmp/jdk17.tar.gz --strip-components=1 -C "$JDK_DIR"
  rm -f /tmp/jdk17.tar.gz
else
  echo "=== [2/4] JDK 17 already installed ==="
fi

# 3. Android Build-Tools 34.0.0
if [ ! -x "$SDK_DIR/build-tools/34.0.0/aapt2" ]; then
  echo "=== [3/4] Installing Android Build-Tools 34.0.0 ==="
  curl -fL "https://dl.google.com/android/repository/build-tools_r34-linux.zip" -o /tmp/bt34.zip
  rm -rf "$SDK_DIR/build-tools/android-14" "$SDK_DIR/build-tools/34.0.0"
  python3 -c "import zipfile; zipfile.ZipFile('/tmp/bt34.zip').extractall('$SDK_DIR/build-tools')"
  mv "$SDK_DIR/build-tools/android-14" "$SDK_DIR/build-tools/34.0.0"
  chmod +x "$SDK_DIR/build-tools/34.0.0/"{aapt2,d8,zipalign,apksigner,dexdump} 2>/dev/null || true
  rm -f /tmp/bt34.zip
else
  echo "=== [3/4] Build-Tools 34.0.0 already installed ==="
fi

# 4. Android Platform 34 (android.jar)
if [ ! -f "$SDK_DIR/platforms/android-34/android.jar" ]; then
  echo "=== [4/4] Installing Android Platform 34 (android.jar) ==="
  PLAT_ZIP="$(curl -fsSL https://dl.google.com/android/repository/repository2-3.xml | grep -oE 'platform-34[^<"]*\.zip' | head -n 1)"
  echo "Downloading: $PLAT_ZIP"
  curl -fL "https://dl.google.com/android/repository/$PLAT_ZIP" -o /tmp/plat34.zip
  rm -rf /tmp/plat34_extract
  python3 -c "import zipfile; zipfile.ZipFile('/tmp/plat34.zip').extractall('/tmp/plat34_extract')"
  EXTRACTED_DIR="$(find /tmp/plat34_extract -mindepth 1 -maxdepth 1 -type d | head -n 1)"
  rm -rf "$SDK_DIR/platforms/android-34"
  mv "$EXTRACTED_DIR" "$SDK_DIR/platforms/android-34"
  rm -rf /tmp/plat34.zip /tmp/plat34_extract
else
  echo "=== [4/4] Android Platform 34 already installed ==="
fi

echo "=== Verification ==="
"$PT_DIR/adb" version | head -n 1
"$JDK_DIR/bin/javac" -version
"$SDK_DIR/build-tools/34.0.0/aapt2" version
ls -lh "$SDK_DIR/platforms/android-34/android.jar"
echo "=== Toolchain ready! ==="
