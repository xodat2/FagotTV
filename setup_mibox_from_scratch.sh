#!/usr/bin/env bash
# ==============================================================================
# Pełna automatyczna konfiguracja Xiaomi TV Box S (3rd Gen / MiTV-AFMU0) od zera
# Użycie:
#   ./setup_mibox_from_scratch.sh 192.168.31.246:5555
#   lub (bez argumentu - użyje domyślnego 192.168.31.246:5555)
# ==============================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
LAUNCHER_DIR="$ROOT_DIR/kottv-launcher"
APKS_DIR="$ROOT_DIR/apks"
if [ -n "${ADB_BIN:-}" ]; then
  :
elif command -v adb >/dev/null 2>&1; then
  ADB_BIN="$(command -v adb)"
else
  ADB_BIN="$HOME/.local/platform-tools/adb"
fi
TARGET="${1:-192.168.31.246:5555}"

echo "=== [1/7] Łączenie z Mi Boxem ($TARGET) ==="
"$ADB_BIN" connect "$TARGET" || true
sleep 1
"$ADB_BIN" -s "$TARGET" wait-for-device
echo "Połączono z: $TARGET"

echo "=== [2/7] Budowanie FagotTv APK (jeśli obecny lokalny toolchain) ==="
if [ -x "$LAUNCHER_DIR/build_and_install.sh" ] && [ -x "$HOME/.local/jdk17/bin/javac" ] && [ -x "$HOME/.local/android-sdk/build-tools/34.0.0/aapt2" ]; then
  "$LAUNCHER_DIR/build_and_install.sh"
else
  echo "Brak lokalnego JDK/SDK — używam gotowego $LAUNCHER_DIR/KotTV-Launcher.apk"
fi

echo "=== [3/7] Instalacja FagotTv Launcher ==="
"$ADB_BIN" -s "$TARGET" install -r "$LAUNCHER_DIR/KotTV-Launcher.apk"

echo "=== [4/7] Nadawanie uprawnień i ustawianie FagotTv jako domyślnego Launchera ==="
"$ADB_BIN" -s "$TARGET" shell "pm grant pl.mibox.kottv android.permission.BLUETOOTH_CONNECT" 2>/dev/null || true
"$ADB_BIN" -s "$TARGET" shell "pm grant pl.mibox.kottv android.permission.BLUETOOTH_SCAN" 2>/dev/null || true
"$ADB_BIN" -s "$TARGET" shell "appops set pl.mibox.kottv GET_USAGE_STATS allow"
"$ADB_BIN" -s "$TARGET" shell "appops set pl.mibox.kottv SYSTEM_ALERT_WINDOW allow"
"$ADB_BIN" -s "$TARGET" shell "settings put secure enabled_accessibility_services pl.mibox.kottv/pl.mibox.kottv.KotAccessibilityService"
"$ADB_BIN" -s "$TARGET" shell "settings put secure accessibility_enabled 1"
"$ADB_BIN" -s "$TARGET" shell "cmd package set-home-activity pl.mibox.kottv/.HomeActivity"
"$ADB_BIN" -s "$TARGET" shell "cmd role add-role-holder android.app.role.HOME pl.mibox.kottv" 2>/dev/null || true

echo "=== [5/7] Instalacja brakujących aplikacji (TiviMate IPTV) ==="
mkdir -p "$APKS_DIR"
if [ ! -f "$APKS_DIR/tivimate.apk" ]; then
  echo "Pobieranie oficjalnego APK TiviMate..."
  curl -fL "https://tivimate.com/apk" -o "$APKS_DIR/tivimate.apk"
fi
if ! "$ADB_BIN" -s "$TARGET" shell "pm path ar.tvplayer.tv" >/dev/null 2>&1; then
  echo "Instalowanie TiviMate (ar.tvplayer.tv)..."
  "$ADB_BIN" -s "$TARGET" install -r "$APKS_DIR/tivimate.apk"
else
  echo "TiviMate (ar.tvplayer.tv) jest już zainstalowane — pomijam, aby nie ruszać ustawień."
fi

echo "=== [6/7] Bezpieczny Debloat (bez pakietów wymaganych w services.jar / Mainline) ==="
# UWAGA KRYTYCZNA (Android 14 MiTV-AFMU0):
# NIGDY nie wyłączaj:
# - com.android.sdksandbox (powoduje RuntimeException w PackageManagerService.getRequiredSdkSandboxPackageName przy starcie!)
# - com.google.android.apps.tv.launcherx, com.google.android.tungsten.setupwraith, com.xiaomi.android.tvsetup.partnercustomizer
# - com.android.printspooler, com.mitv.tvhome.atv, com.mitv.gallery, com.xiaomi.mitv.smartshare, com.xiaomi.tvqs.overseas.y24
# - modułów Mainline (adservices, ondevicepersonalization, federatedcompute, healthconnect, ext.services)

SAFE_BLOAT_SYS=(
  com.google.android.katniss
  com.google.android.apps.tv.dreamx
  com.android.dreams.basic
  com.mitv.tvhome.mitvplus
  com.miui.tv.analytics
  com.xiaomi.statistic
  com.xiaomi.mi_connect_service
  com.xiaomi.mitv.updateservice
  com.xiaomi.mimusic2
  com.mitv.videoplayer
  com.xiaomi.mitv.mediaexplorer
  com.xiaomi.wfdsinkhelperservice
  com.xiaomo.tv.milegal
  com.xm.webcontent
  com.google.android.feedback
  com.android.tv.feedbackconsent
  com.google.android.play.games
  com.google.android.marvin.talkback
  com.google.android.tts
)

for pkg in "${SAFE_BLOAT_SYS[@]}"; do
  "$ADB_BIN" -s "$TARGET" shell "pm disable-user --user 0 $pkg && am force-stop $pkg" 2>/dev/null || true
done

# Odinstalowanie niechcianych aplikacji 3rd-party (jeśli obecne)
UNWANTED_3P=(
  dev.vodik7.tvquickactions
  com.alphainventor.filemanager
  com.crunchyroll.crunchyroid
  com.ibostore.meplayerib4k
  com.rma.speedtesttv
  com.skyshowtime.skyshowtime.google
  com.tcl.browser
  com.yablio.sendfilestotv
  org.videolan.vlc
  pl.cyfrowypolsat.cpgo
  pl.streamonline.playlive
)
for pkg in "${UNWANTED_3P[@]}"; do
  if [ "$pkg" = "dev.vodik7.tvquickactions" ]; then
    "$ADB_BIN" -s "$TARGET" shell "pm disable-user --user 0 $pkg" 2>/dev/null || true
  else
    "$ADB_BIN" -s "$TARGET" shell "pm uninstall $pkg" 2>/dev/null || true
  fi
done

echo "=== [7/7] Optymalizacja animacji (0.5x) i uruchomienie FagotTv ==="
"$ADB_BIN" -s "$TARGET" shell "settings put global window_animation_scale 0.5; settings put global transition_animation_scale 0.5; settings put global animator_duration_scale 0.5"
"$ADB_BIN" -s "$TARGET" shell "am start -n pl.mibox.kottv/.HomeActivity && am kill com.google.android.apps.tv.launcherx"

echo "=== GOTOWE! FagotTv zainstalowany i skonfigurowany. ==="
