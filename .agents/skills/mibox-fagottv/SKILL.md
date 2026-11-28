---
name: mibox-fagottv
description: >-
  Complete runbook and safety rules for modifying, debloating, building, and
  deploying the custom FagotTv launcher (pl.mibox.kottv) on Xiaomi TV Box S
  (3rd Gen / MiTV-AFMU0 / twilight, Android TV 14). Use whenever working on
  Mi Box firmware tweaks, ADB setup, debloat scripts, remote remapping,
  Bluetooth Audeze Maxwell guard, or FagotTv launcher UI/animations.
---

# Xiaomi TV Box S (3rd Gen) — FagotTv & Safe Debloat Skill

This skill gives an agent full context on the **FagotTv (`pl.mibox.kottv`)** project for **Xiaomi TV Box S (3rd Gen / `MiTV-AFMU0`, codename `twilight`, Amlogic SoC, Android TV 14 / API 34, build `UKG3.250826.001.V816.0.11.0.UZFAABX`, 1.8 GB usable RAM)**, including the **critical bootloop/brick post-mortem** and exact build/deploy workflows.

---

## 1. CRITICAL: How the Initial Brick Happened & How to NEVER Repeat It

> **STOP AND READ THIS BEFORE RUNNING ANY `pm disable-user`, `pm uninstall`, OR `adb shell` DEBLOAT COMMAND.**

During initial debloating of this Mi Box (`Android 14 / V816.0.11.0.UZFAABX`), disabling certain system/Mainline packages caused a **hard bootloop followed by an automatic wipe (mandatory Factory Reset)**. Reverse-engineering `/system/framework/services.jar` revealed the exact kill chain:

1. At boot, `PackageManagerService.getRequiredSdkSandboxPackageName()` queries `SdkSandboxService` with flags `0x001c0000` (which **excludes disabled components**).
2. If **`com.android.sdksandbox`** is disabled (`pm disable-user`), it throws `RuntimeException("There should exactly one sdk sandbox package; found 0")` and **crashes `system_server`**.
3. After **5 consecutive crashes**, Xiaomi's proprietary `SystemServer.performClearDalvik()` sets `sys.powerctl = "reboot,clear dalvik"`.
4. That clears `/data/system` (`packages.xml`, `locksettings.db`), creating a **File-Based Encryption (FBE) key mismatch** between `vold` (`/data/misc/vold/user_keys/ce/0/current`) and `/data/system_de/0/spblob/`, making `/data` unbootable and **forcing a full Factory Reset** (losing all apps & TiviMate settings).

### Absolute DO-NOT-DISABLE Blacklist
**NEVER** run `pm disable-user`, `pm uninstall --user 0`, or `pm hide` on:
- **Mainline / SDK Sandbox modules:**
  `com.android.sdksandbox`, `com.android.adservices.api`, `com.android.ondevicepersonalization.services`, `com.android.federatedcompute.services`, `com.android.healthconnect.controller`, `com.android.health.connect.backuprestore`, `com.google.android.ext.services`, `com.google.android.permissioncontroller`
- **Packages hardcoded in Xiaomi's `services.jar` (`MiTVDisplayInjector`, `ProcessList`, `LaunchOtherAppsUtils`, `DefaultPermissionGrantPolicy`):**
  `com.google.android.apps.tv.launcherx`, `com.google.android.tungsten.setupwraith`, `com.xiaomi.android.tvsetup.partnercustomizer`, `com.android.printspooler`, `com.mitv.tvhome.atv`, `com.mitv.tvhome.oemtab`, `com.mitv.tvhome.michannel`, `com.mitv.gallery`, `com.xiaomi.mitv.smartshare`, `com.xiaomi.tvqs.overseas.y24`

### Safe Way to Replace Stock Launcher (`launcherx`)
**Never disable `com.google.android.apps.tv.launcherx`.** Instead, override it safely:
1. Keep `android:directBootAware="true"` on `Application`, `HomeActivity`, `KotAccessibilityService`, and `BootReceiver`, and store all `SharedPreferences` in `DeviceProtectedStorage`.
2. Register `FagotTv` as default `HOME`:
   ```bash
   adb shell "cmd package set-home-activity pl.mibox.kottv/.HomeActivity"
   adb shell "cmd role add-role-holder android.app.role.HOME pl.mibox.kottv"
   ```
3. Let `KotAccessibilityService` intercept `KEYCODE_HOME` and `TYPE_WINDOW_STATE_CHANGED` for `com.google.android.apps.tv.launcherx`, immediately relaunch `HomeActivity`, and call `am.killBackgroundProcesses("com.google.android.apps.tv.launcherx")`.

For the full safe/unsafe package tables and recovery scripts, see [references/brick-and-debloat.md](./references/brick-and-debloat.md).

---

## 2. Setting Up a New Computer (Fresh Linux / WSL2 Host)

The project builds **without Gradle** (~3 seconds per build) using a lightweight local toolchain in `~/.local/`:
- `~/.local/platform-tools/adb`
- `~/.local/jdk17` (Temurin JDK 17)
- `~/.local/android-sdk/build-tools/34.0.0` (`aapt2`, `d8`, `zipalign`, `apksigner`)
- `~/.local/android-sdk/platforms/android-34/android.jar`

### Steps on a Fresh Machine
1. Run the bundled toolchain installer:
   ```bash
   bash .agents/skills/mibox-fagottv/scripts/install_toolchain.sh
   ```
2. **Clean Windows ADS files before building:** if the project was copied from Windows, remove `*:Zone.Identifier` files first — otherwise `aapt2 compile --dir res` fails:
   ```bash
   find . -name '*:Zone.Identifier' -delete
   ```
3. **Connect to Mi Box over Wireless Debugging:**
   - First-time pairing (user provides IP, pairing port, and 6-digit code from TV Developer Options):
     ```bash
     ~/.local/platform-tools/adb pair <IP>:<PAIR_PORT> <6_DIGIT_CODE>
     ```
   - Connect (usually port `5555` or the port shown under Wireless Debugging):
     ```bash
     ~/.local/platform-tools/adb connect <IP>:5555
     ~/.local/platform-tools/adb devices -l
     ```
   *(Optional: on WSL2 with USB A-to-A cable, Windows `adb.exe` can be called directly without `usbipd` if RSA keys in `~/.android/adbkey` match.)*

---

## 3. Build, Deploy & Verification Workflow

### Build & Install FagotTv APK
```bash
./kottv-launcher/build_and_install.sh
~/.local/platform-tools/adb -s 192.168.31.246:5555 install -r kottv-launcher/KotTV-Launcher.apk
```

### Ensure Accessibility Service Stays Bound After `install -r`
Always re-assert the accessibility service after installing an update:
```bash
~/.local/platform-tools/adb -s 192.168.31.246:5555 shell \
  "settings put secure enabled_accessibility_services pl.mibox.kottv/pl.mibox.kottv.KotAccessibilityService; \
   settings put secure accessibility_enabled 1"
```
If the service didn't rebind immediately, toggle it off (`''`), `sleep 0.5`, then re-enable it.

### Full Setup After Factory Reset
```bash
./setup_mibox_from_scratch.sh 192.168.31.246:5555
```
*Note:* `setup_mibox_from_scratch.sh` never overwrites an existing TiviMate (`ar.tvplayer.tv`) installation so IPTV playlists/settings stay intact.

### Visual & Performance Verification
- **Capture live TV screenshot:**
  ```bash
  ~/.local/platform-tools/adb -s 192.168.31.246:5555 exec-out screencap -p > /tmp/screen.png
  ```
  *Etiquette:* Check whether the user is actively watching TiviMate/Netflix before forcing `am start -n pl.mibox.kottv/.HomeActivity` or sending D-pad `input keyevent` commands!
- **Check crashes:**
  ```bash
  ~/.local/platform-tools/adb -s 192.168.31.246:5555 logcat -d -t 80 | grep -iE 'AndroidRuntime|FATAL|kottv|FagotTv'
  ```
- **Check smoothness (60 Hz / 16.6 ms GPU budget):**
  ```bash
  ~/.local/platform-tools/adb -s 192.168.31.246:5555 shell "dumpsys gfxinfo pl.mibox.kottv | grep -E 'Total frames|Janky frames|percentile'"
  ```

---

## 4. Engineering Rules for FagotTv (`pl.mibox.kottv`)

Read [references/architecture-and-ui.md](./references/architecture-and-ui.md) before editing Java files. Key constraints to always respect:

1. **Display geometry:** Physical `3840x2160`, override `1920x1080` at `320 dpi` -> exact Android TV dp canvas is **`960dp x 540dp`**. Design layouts to fit cleanly inside `960dp` width (4-column app grid uses `4 * 222dp + 68dp padding = 956dp`).
2. **1.8 GB RAM & smooth GPU animations:**
   - **Downscale all new PNG stickers** (e.g., via JDK `Graphics2D` multi-step bicubic) to ~`260px` max side (`~50 KB`) before placing in `res/drawable-nodpi/`. Never ship raw 3000px PNGs.
   - **Never rely on `ObjectAnimator` for real-time speeds:** `setup_mibox_from_scratch.sh` sets `animator_duration_scale = 0.5`, which doubles `ObjectAnimator` speed. Use `Choreographer.FrameCallback` with `frameTimeNanos` instead.
   - Use `View.LAYER_TYPE_HARDWARE` for continuously rotating views (`cat_spin.png`), cache static custom-drawn art (like pine garlands) to a single `Bitmap`, allocate zero objects in `onDraw()`, throttle non-critical background effects to ~24 fps, and **stop all callbacks in `onPause()` and `onDestroy()`** (0% overhead while streaming video).
3. **Hidden Bluetooth APIs:** Keep `targetSdkVersion="28"` in `AndroidManifest.xml` so `BluetoothHelper.unlockHiddenApis()` (`VMRuntime.setHiddenApiExemptions("L")`) can invoke `BluetoothA2dp.connect/disconnect/setConnectionPolicy`, `BluetoothDevice.removeBond`, and `getBatteryLevel`.
4. **Remote keys:** Xiaomi remote `APPS` button sends `KEYCODE_ALL_APPS` (`284`, vendor keylayout `Vendor_2717_Product_32b9.kl`: `key 216 ALL_APPS`). Note that `adb shell input keyevent 284` may be intercepted differently than a physical Bluetooth remote press.
5. **Direct-boot safety:** Any new `SharedPreferences` must use `context.createDeviceProtectedStorageContext()`.
