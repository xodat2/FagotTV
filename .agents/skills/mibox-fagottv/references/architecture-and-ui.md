# FagotTv (`pl.mibox.kottv`) Architecture & UI Reference

**Current Version:** `1.3` (`versionCode="4"`, `minSdkVersion="26"`, `targetSdkVersion="28"`)
**Source Root:** `kottv-launcher/src/pl/mibox/kottv/`
**Resources Root:** `kottv-launcher/res/`
**Build Script:** `kottv-launcher/build_and_install.sh` -> outputs `kottv-launcher/KotTV-Launcher.apk` (signed with `kottv-launcher/debug.keystore`)

---

## 1. Java Source Map

| File | Responsibilities |
|---|---|
| `HomeActivity.java` | Main Night Mode launcher (`960dp x 540dp` canvas). Top bar: `cat_header_santa.png`, `FagotTv` + Polish clock (`HH:mm • EEEE, d MMM`), spinning `cat_spin.png` (1 full 360° rev / 4s via `Choreographer` + `LAYER_TYPE_HARDWARE`), `🎧 Audeze` status pill, `[🔗 Połącz BT]`, `[🔌 Rozłącz BT]`, `[📡 Menu BT]`, `[Clean XXX MB]`, `[⚙️ Ustawienia]`. Below: **Kontynuuj oglądanie** horizontal row + **Twoje aplikacje** 4-column `GridLayout` (`208dp x 112dp` tiles) + `➕ Dodaj / Ukryj` tile. Long-press `OK` or press `MENU` to reorder/hide/kill apps. Hosts `ChristmasDecorView` overlay on top of the root `FrameLayout`. |
| `KotAccessibilityService.java` | Background `AccessibilityService` (`directBootAware="true"`). Intercepts `KEYCODE_ALL_APPS` (`284`) -> toggles compact right-side Quick Menu (`300dp`, `TYPE_ACCESSIBILITY_OVERLAY`) over any running app; intercepts `KEYCODE_HOME` and `TYPE_WINDOW_STATE_CHANGED` for `launcherx` -> switches to `HomeActivity` and kills `launcherx`. Also provides the full-height right-side **Bluetooth Sidebar** (`320dp`, `showBluetoothSidebarOverlay()`), live Polish Date & Time (`🕐 HH:mm • EEEE, d MMM`, refreshed every 10s while visible), festive `MiniLightsStrip` at the top of both overlays, floating cat toasts (`showFloatingToast`), and the background auto-connect blocker for **Audeze Maxwell BT**. |
| `BluetoothHelper.java` | Unlocks Android hidden APIs via double reflection (`VMRuntime.setHiddenApiExemptions("L")`). Manages `BluetoothA2dp` and `BluetoothHeadset` proxies (`connect`, `disconnect`, `setConnectionPolicy(100/0)`, `removeBond`, `getBatteryLevel`). Hardcoded target headphone MAC: **`E0:49:ED:04:05:76`** (Audeze Maxwell BT). Persists `audeze_block_autoconnect` flag in `DeviceProtectedStorage`. |
| `AppRepository.java` | Queries `LEANBACK_LAUNCHER` + `LAUNCHER` activities while filtering out Xiaomi/Google bloat (`IGNORED_BLOAT_PKGS` + `com.mitv.*`/`com.xiaomi.*`/`com.miui.*`). Persists custom app order (`DEFAULT_PINNED_ORDER`), hidden packages, launch history, and last-clean timestamp in `DeviceProtectedStorage`. Combines `content://android.media.tv/watch_next_program` + `UsageStatsManager` for "Kontynuuj oglądanie" and recent open apps. Handles `cleanAllApps()` / `killSingleApp()` without touching `ESSENTIAL_SYSTEM_PKGS`. |
| `BootReceiver.java` | Listens for `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`, `QUICKBOOT_POWERON` (`directBootAware="true"`). Initializes BT proxies, enforces Audeze auto-connect block on boot, launches `HomeActivity`, and kills `launcherx` after 2.5s. |
| `ChristmasDecorView.java` | Lightweight non-interactive festive overlay for `HomeActivity`: caches static 5-swag evergreen pine garland, gold tinsel flecks, red ribbon bows, mini baubles, and corner sprigs into a single `Bitmap`; animates 31 twinkling multi-color fairy light bulbs + 36 gentle falling snowflakes at ~24 fps (~42 ms throttle, zero allocations in `onDraw()`). Also provides `ChristmasDecorView.MiniLightsStrip` (9-bulb twinkling garland) used at the top of `KotAccessibilityService` side menus. |

---

## 2. Drawable Assets Mapping (`kot/` -> `kottv-launcher/res/drawable-nodpi/`)

All PNGs in `drawable-nodpi/` are downscaled to ~`129–260px` (~43–111 KB) to keep RAM usage minimal on 1.8 GB RAM hardware:

| Source File in `kot/` | Drawable in APK | Usage |
|---|---|---|
| `stickers_uuid_b6c693e8-14ca-4e2e-9215-2adc01c096f3.png` | `cat_header.png` | App icon (`AndroidManifest.xml`), base image for Santa variant |
| *(generated from `cat_header.png`)* | `cat_header_santa.png` | Fagot wearing a Santa hat in `HomeActivity` top bar & BT sidebar header |
| `stickers_uuid_0560c8e4-0856-4786-99c6-f19fa2478cec.png` | `cat_spin.png` | Spinning 360° (1 rev / 4s, GPU hardware layer) sticker next to `FagotTv` |
| `stickers_uuid_b69a9aef-fdd2-4a00-b85c-1ab4d15177af.png` | `cat_hover.png` | Slides up in bottom-right corner of focused app tile / Watch Next card |
| `stickers_uuid_5e036482-de3c-4514-9029-70db3ed82368.png` | `cat_click.png` | Replaces clicked app tile for `2000ms` while the app launches immediately (25ms frame handoff) |
| `stickers_uuid_77f3c9ce-7cd3-4740-bfc4-a39014d5c4d5.png` | `cat_watch_next.png` | Section header icon for "Kontynuuj oglądanie" |
| `stickers_uuid_9034d49a-d1e0-4a60-85a3-074aa03c49db.png` | `cat_clean.png` | "Clean RAM" button & floating toast |
| `stickers_uuid_5d0ff14f-cfc2-4b3f-886a-3b08ef31169b.png` | `cat_overlay.png` | Quick `APPS` menu header & "Dodaj / Ukryj" tile |

---

## 3. Default Pinned User Apps

1. TiviMate IPTV (`ar.tvplayer.tv`, offline backup in `apks/tivimate.apk`)
2. YouTube (`com.google.android.youtube.tv`)
3. Netflix (`com.netflix.ninja`)
4. HBO Max (`com.wbd.stream`)
5. CANAL+ (`com.canal.android.canal`)
6. Disney+ (`com.disney.disneyplus`)
7. Prime Video (`com.amazon.amazonvideo.livingroom`)
8. Player (`pl.tvn.player.tv`)
9. TVP VOD (`com.tvp.vodtv.tv`)
10. YT Music (`com.google.android.youtube.tvmusic`)
11. Sklep Google Play (`com.android.vending`)

---

## 4. Layout & Animation Notes

- **Top bar horizontal budget (`892dp` usable inside `34dp` side padding):**
  `cat_header_santa` (`48dp`+`8dp`) + `brandCol` (~`135dp`+`10dp`) + `spinSlot` (`88dp`+`10dp`) + `audezePill` (`weight=1f`, ~`100dp`+`8dp`) + 5 compact pill buttons (`9dp` horizontal padding, `6dp` right margin, `11.5sp` text). Keep `audezeLabel` short (`"🎧 Audeze"`) and RAM button short (`"Clean XXX MB"`) so nothing wraps or ellipsizes.
- **Seasonality / toggling Christmas decorations:** To disable Christmas decorations later without deleting code, swap `R.drawable.cat_header_santa` back to `R.drawable.cat_header` in `HomeActivity.java` and `KotAccessibilityService.java`, and remove/comment out `mChristmasDecorView` and `mOverlayLightsStrip`.
