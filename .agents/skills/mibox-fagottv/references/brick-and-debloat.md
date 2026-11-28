# Brick Post-Mortem & Safe Debloat Reference (Xiaomi TV Box S 3rd Gen)

**Target firmware:** Android TV 14 (API 34), `MiTV-AFMU0` (`twilight`), build `UKG3.250826.001.V816.0.11.0.UZFAABX`.

---

## 1. Exact Root Cause of the Bootloop / Factory Reset Brick

Obtained from decompiling `/system/framework/services.jar` off the device:

1. **Trigger:** Disabling `com.android.sdksandbox` (via `pm disable-user --user 0 com.android.sdksandbox`) or critical Mainline / Xiaomi-hardcoded packages.
2. **Crash:** During early boot, `PackageManagerService.getRequiredSdkSandboxPackageName()` resolves `SdkSandboxService` with flags `0x001c0000` (does **not** include `MATCH_DISABLED_COMPONENTS`). When `com.android.sdksandbox` is disabled, it returns 0 matches and throws:
   ```text
   RuntimeException: There should exactly one sdk sandbox package; found 0
   ```
   This kills `system_server` immediately on every boot attempt.
3. **Wipe cascade (Xiaomi-specific):** After **5 consecutive `system_server` crashes**, Xiaomi's custom `SystemServer.performClearDalvik()` triggers:
   ```text
   sys.powerctl = "reboot,clear dalvik"
   ```
   This clears `/data/system` (`packages.xml` and `locksettings.db`).
4. **Unrecoverable FBE mismatch:** Clearing `/data/system` desynchronizes File-Based Encryption (FBE) keys between `vold` (`/data/misc/vold/user_keys/ce/0/current`) and `/data/system_de/0/spblob/`. Android Recovery then blocks boot and forces a **Factory Reset**.

---

## 2. NEVER DISABLE — Protected Package Blacklist

### A. Android 14 Mainline / Runtime Modules
- `com.android.sdksandbox` *(direct bootloop trigger)*
- `com.android.adservices.api`
- `com.android.ondevicepersonalization.services`
- `com.android.federatedcompute.services`
- `com.android.healthconnect.controller`
- `com.android.health.connect.backuprestore`
- `com.google.android.ext.services`
- `com.google.android.permissioncontroller`

### B. Hardcoded in Xiaomi `services.jar`
Referenced directly in `MiTVDisplayInjector`, `ProcessList`, `LaunchOtherAppsUtils`, and `DefaultPermissionGrantPolicy`:
- `com.google.android.apps.tv.launcherx` *(intercept via `KotAccessibilityService`, NEVER disable)*
- `com.google.android.tungsten.setupwraith`
- `com.xiaomi.android.tvsetup.partnercustomizer`
- `com.android.printspooler`
- `com.mitv.tvhome.atv`
- `com.mitv.tvhome.oemtab`
- `com.mitv.tvhome.michannel`
- `com.mitv.gallery`
- `com.xiaomi.mitv.smartshare`
- `com.xiaomi.tvqs.overseas.y24`

### C. Core Services Kept Active for User Features
- `com.google.android.apps.mediashell` (Chromecast)
- `com.google.android.gms`, `com.google.android.gsf`, `com.android.vending` (Google Play Services & Store)
- `com.android.bluetooth`, `com.mi.bluetooth`, `com.google.android.tv.remote.service` (BT & Xiaomi RC remote)
- `com.droidlogic`, `com.dolby.android.audio.service` (Amlogic display/audio & Dolby)

---

## 3. Verified SAFE Debloat List (`pm disable-user --user 0`)

Verified reboot-safe on `V816.0.11.0.UZFAABX` (frees ~550+ MB RAM on a 1.8 GB device):

| Package | Purpose | Approx. RAM Saved |
|---|---|---|
| `com.google.android.katniss` | Google Assistant voice search | ~189 MB |
| `com.google.android.apps.tv.dreamx` | Ambient / SmartHome screensaver | ~183 MB |
| `com.android.dreams.basic` | Basic screensaver | — |
| `com.mitv.tvhome.mitvplus` | Xiaomi TV+ | — |
| `com.miui.tv.analytics`, `com.xiaomi.statistic` | Xiaomi telemetry | ~55 MB |
| `com.xiaomi.mi_connect_service` | Xiaomi Mi Connect | ~61 MB |
| `com.xiaomi.mitv.updateservice` | Xiaomi OTA updater | ~67 MB |
| `com.xiaomi.mimusic2` | Xiaomi Music | — |
| `com.mitv.videoplayer` | Stock Xiaomi Video Player | — |
| `com.xiaomi.mitv.mediaexplorer` | Xiaomi Media Explorer | — |
| `com.xiaomi.wfdsinkhelperservice` | Miracast/WFD sink helper | — |
| `com.xiaomo.tv.milegal`, `com.xm.webcontent` | Legal / web content stubs | — |
| `com.google.android.feedback`, `com.android.tv.feedbackconsent` | Feedback agents | — |
| `com.google.android.play.games` | Google Play Games | — |
| `com.google.android.marvin.talkback`, `com.google.android.tts` | TalkBack & TTS | — |

### Unwanted 3rd-Party Apps Cleaned by `setup_mibox_from_scratch.sh`
- Disabled: `dev.vodik7.tvquickactions` (replaced by built-in `KotAccessibilityService` overlay & BT sidebar)
- Uninstalled: `com.alphainventor.filemanager`, `com.crunchyroll.crunchyroid`, `com.ibostore.meplayerib4k`, `com.rma.speedtesttv`, `com.skyshowtime.skyshowtime.google`, `com.tcl.browser`, `com.yablio.sendfilestotv`, `org.videolan.vlc`, `pl.cyfrowypolsat.cpgo`, `pl.streamonline.playlive`

---

## 4. Recovery & Backup Scripts

- **Re-enable all original system packages & restore `1.0x` animation scales:**
  ```bash
  ./backup/restore_bloat.sh
  ```
  Reads `backup/enabled_packages_initial.txt` captured before any modifications.
- **Full rebuild after Factory Reset:**
  ```bash
  ./setup_mibox_from_scratch.sh 192.168.31.246:5555
  ```
  Installs `FagotTv`, grants `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, `GET_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, enables `KotAccessibilityService`, sets `HOME` activity/role, installs `apks/tivimate.apk` only if missing, applies the safe debloat list, and sets animation scales to `0.5x`.
