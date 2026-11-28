# Xiaomi TV Box S (3rd Gen) — Dokumentacja Projektu FagotTv & Debloat

Dokumentacja techniczna dla kolejnych sesji / czatów, zawierająca pełną architekturę customowego launchera **FagotTv** (`pl.mibox.kottv`), bezpiecznego debloatu, mapowania pilota oraz wnioski z inżynierii wstecznej `services.jar` tego modelu.

---

## 1. Dane urządzenia i środowiska
- **Model:** Xiaomi TV Box S (3rd Gen) / `MiTV-AFMU0` (kod: `twilight`, SoC: Amlogic)
- **System:** Android TV 14 (API 34), kompilacja `UKG3.250826.001.V816.0.11.0.UZFAABX`
- **Pamięć RAM:** 1.8 GB użytecznego RAM-u
- **Środowisko robocze (host):** Ubuntu 24.04 w WSL2 (`/files/antigravity/mibox`)
  - Linux ADB: `~/.local/platform-tools/adb` (po Wi-Fi, np. `192.168.31.246:5555`)
  - Windows ADB (po kablu USB A→A bezpośrednio z WSL2, bez potrzeby `usbipd`):
    `/mnt/c/Users/xodat/pt/adb.exe -P 5038` *(używa tego samego klucza RSA z `~/.android/adbkey` skopiowanego do `C:\Users\xodat\.android\`)*
  - Toolchain Android (bez Gradle — budowanie APK trwa ~3 sekundy):
    - JDK 17: `~/.local/jdk17`
    - Android Build-Tools 34.0.0 (`aapt2`, `d8`, `zipalign`, `apksigner`, `dexdump`): `~/.local/android-sdk/build-tools/34.0.0`
    - Android Platform 34 (`android.jar`): `~/.local/android-sdk/platforms/android-34/android.jar`

---

## 2. Szybka instalacja od zera (po Factory Reset / Wipe)
Wystarczy włączyć **Debugowanie USB** w Opcjach programisty na boxie i uruchomić jeden skrypt:
```bash
chmod +x /files/antigravity/mibox/setup_mibox_from_scratch.sh
/files/antigravity/mibox/setup_mibox_from_scratch.sh 192.168.31.246:5555
```
Skrypt automatycznie:
1. Kompiluje i podpisuje `FagotTv` (`/files/antigravity/mibox/kottv-launcher/KotTV-Launcher.apk`).
2. Instaluje `FagotTv`, nadaje uprawnienia (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, `GET_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`), włącza usługę `KotAccessibilityService` i ustawia `FagotTv` jako domyślny `HOME`.
3. Instaluje **TiviMate IPTV** (`ar.tvplayer.tv`) z `/files/antigravity/mibox/apks/tivimate.apk` (jeśli jeszcze nie jest zainstalowane — nigdy nie nadpisuje danych istniejącego TiviMate).
4. Wykonuje **bezpieczny debloat** i ustawia animacje na `0.5x`.

W razie potrzeby przywrócenia wszystkich pakietów systemowych:
```bash
/files/antigravity/mibox/backup/restore_bloat.sh
```

---

## 3. KRYTYCZNE ZASADY BEZPIECZEŃSTWA STARTU (z dekompilacji `/system/framework/services.jar`)
Na tym konkretnym firmware (`V816.0.11.0.UZFAABX`, Android 14) **NIGDY nie wolno wyłączać (`pm disable-user`)** następujących pakietów:

1. **`com.android.sdksandbox`** (oraz innych modułów Mainline: `com.android.adservices.api`, `com.android.ondevicepersonalization.services`, `com.android.federatedcompute.services`, `com.android.healthconnect.controller`, `com.android.health.connect.backuprestore`, `com.google.android.ext.services`, `com.google.android.permissioncontroller`):
   - **Powód:** Przy starcie systemu `PackageManagerService.getRequiredSdkSandboxPackageName()` odpytuje `SdkSandboxService` z flagami `0x001c0000` (bez `MATCH_DISABLED_COMPONENTS`). Jeśli `com.android.sdksandbox` jest wyłączony, rzuca `RuntimeException("There should exactly one sdk sandbox package; found 0")` i zabija `system_server`.
   - Po 5 crashach z rzędu autorska metoda Xiaomi `SystemServer.performClearDalvik()` wywołuje `sys.powerctl = "reboot,clear dalvik"`, co czyści `/data/system` (`packages.xml` i `locksettings.db`), powodując rozjazd kluczy FBE (`vold` `/data/misc/vold/user_keys/ce/0/current` vs `/data/system_de/0/spblob/`) i wymuszając Factory Reset.
2. **Pakiety zahardkodowane w klasach Xiaomi w `services.jar` (`MiTVDisplayInjector`, `ProcessList`, `LaunchOtherAppsUtils`, `DefaultPermissionGrantPolicy`):**
   - `com.google.android.apps.tv.launcherx`
   - `com.google.android.tungsten.setupwraith`
   - `com.xiaomi.android.tvsetup.partnercustomizer`
   - `com.android.printspooler`
   - `com.mitv.tvhome.atv`, `com.mitv.tvhome.oemtab`, `com.mitv.tvhome.michannel`, `com.mitv.gallery`, `com.xiaomi.mitv.smartshare`, `com.xiaomi.tvqs.overseas.y24`
   - **Jak zastępujemy domyślny launcher (`launcherx`) bez wyłączania go w `PackageManager`:**
     - `FagotTv` ma `android:directBootAware="true"` na aplikacji, `HomeActivity`, `KotAccessibilityService` i `BootReceiver` oraz używa `DeviceProtectedStorage` dla `SharedPreferences`.
     - `FagotTv` jest ustawiony przez `cmd package set-home-activity pl.mibox.kottv/.HomeActivity` oraz `cmd role add-role-holder android.app.role.HOME pl.mibox.kottv`.
     - `KotAccessibilityService` przechwytuje klawisz `KEYCODE_HOME` oraz zdarzenie `TYPE_WINDOW_STATE_CHANGED` pakietu `com.google.android.apps.tv.launcherx` — gdy tylko przy starcie systemu `MiTVDisplayInjector` próbuje odpalić `launcherx`, usługa natychmiast przełącza widok na `FagotTv` i ubija proces `launcherx` w tle (`killBackgroundProcesses`).

---

## 4. Lista zachowanych aplikacji i wyłączonego bloatu
### Aplikacje użytkownika na ekranie głównym:
1. **TiviMate IPTV** (`ar.tvplayer.tv`) — lokalna kopia APK w `/files/antigravity/mibox/apks/tivimate.apk`
2. **YouTube** (`com.google.android.youtube.tv`)
3. **Netflix** (`com.netflix.ninja`)
4. **HBO Max** (`com.wbd.stream`)
5. **CANAL+** (`com.canal.android.canal`)
6. **Disney+** (`com.disney.disneyplus`)
7. **Prime Video** (`com.amazon.amazonvideo.livingroom`)
8. **Player** (`pl.tvn.player.tv`)
9. **TVP VOD** (`com.tvp.vodtv.tv`)
10. **YT Music** (`com.google.android.youtube.tvmusic`)
11. **Sklep Google Play** (`com.android.vending`)
*(Oraz w tle **Chromecast** `com.google.android.apps.mediashell` i usługi Google Play `com.google.android.gms`)*.

### Bezpiecznie wyłączony bloat (`pm disable-user --user 0`):
- `com.google.android.katniss` (Asystent głosowy Google — oszczędność ~189 MB RAM)
- `com.google.android.apps.tv.dreamx` + `com.android.dreams.basic` (Wygaszacz Ambient / SmartHome — oszczędność ~183 MB RAM)
- `com.mitv.tvhome.mitvplus` (Xiaomi TV+)
- `com.miui.tv.analytics`, `com.xiaomi.statistic` (Telemetria Xiaomi — ~55 MB RAM)
- `com.xiaomi.mi_connect_service` (~61 MB RAM)
- `com.xiaomi.mitv.updateservice` (~67 MB RAM)
- `com.xiaomi.mimusic2`, `com.mitv.videoplayer`, `com.xiaomi.mitv.mediaexplorer`, `com.xiaomi.wfdsinkhelperservice`, `com.xiaomo.tv.milegal`, `com.xm.webcontent`
- `com.google.android.feedback`, `com.android.tv.feedbackconsent`, `com.google.android.play.games`, `com.google.android.marvin.talkback`, `com.google.android.tts`

---

## 5. Architektura aplikacji FagotTv (`/files/antigravity/mibox/kottv-launcher/`)

### Struktura plików:
- `AndroidManifest.xml` — deklaracja `HomeActivity`, `KotAccessibilityService`, `BootReceiver` (`directBootAware="true"`, `targetSdkVersion="28"` pod refleksję ukrytych API Bluetooth).
- `build_and_install.sh` — skrypt budujący APK (`aapt2` → `javac` → `d8` → `jar` → `zipalign` → `apksigner`).
- `src/pl/mibox/kottv/HomeActivity.java` — główny ekran launchera (Night Mode):
  - **Nagłówek:** Fagot (`cat_header.png`), tytuł **FagotTv**, zegar, pigułka statusu **Audeze Maxwell BT** (`E0:49:ED:04:05:76`), szybkie przyciski **[🔗 Połącz BT]**, **[🔌 Rozłącz BT]**, **[📡 Menu BT]**, **[🧹 Clean (XXX MB wolne)]** (`cat_clean.png`), **[⚙️ Ustawienia]**.
  - **Rząd „Kontynuuj oglądanie”** (`cat_watch_next.png`) — łączy dane z `content://android.media.tv/watch_next_program` oraz ostatnio używane aplikacje VOD z `UsageStatsManager`.
  - **Siatka „Twoje aplikacje” (4 kolumny):**
    - Podczas najechania na kafelek w **prawym dolnym rogu** wysuwa się kot `cat_hover.png` (`stickers_uuid_b69a9aef-fdd2-4a00-b85c-1ab4d15177af.png`).
    - Po kliknięciu `OK` aplikacja odpala się **od razu** (w kolejnej klatce UI, bez sztucznego opóźnienia), a kafelek na **2 sekundy (`2000ms`)** zamienia się w oceniającego Fagota `cat_click.png` (`stickers_uuid_5e036482-de3c-4514-9029-70db3ed82368.png`).
    - Przytrzymanie `OK` (lub przycisk `MENU` na pilocie) otwiera menu zmiany kolejności (**Przesuń w lewo / w prawo**), ukrywania aplikacji lub wymuszenia jej zamknięcia.
    - Kafelek **➕ Dodaj / Ukryj** na końcu siatki pozwala zarządzać widocznością wszystkich aplikacji i otwierać Sklep Play.
- `src/pl/mibox/kottv/KotAccessibilityService.java` — usługa w tle:
  - Przechwytuje przycisk **`APPS`** na pilocie Xiaomi (`KEYCODE_ALL_APPS = 284`, w `/vendor/usr/keylayout/Vendor_2717_Product_32b9.kl`: `key 216 ALL_APPS`) i rysuje kompaktowe pływające menu (`TYPE_ACCESSIBILITY_OVERLAY`, szerokość `300dp`) na wierzchu aktualnie oglądanej aplikacji bez jej wyłączania.
  - Zawiera też **Boczny Panel Bluetooth (`showBluetoothSidebarOverlay`)** — wysuwany z prawej strony pasek (`320dp`) w stylu Android TV / `tvQuickActions`, z listą wszystkich sparowanych urządzeń Bluetooth (`OK` = Połącz/Rozłącz, przytrzymanie `OK` = Rozparuj) oraz przyciskiem **➕ Sparuj nowe urządzenie** na górze.
  - Pilnuje w tle blokady auto-łączenia dla słuchawek **Audeze Maxwell BT** (`E0:49:ED:04:05:76`): po kliknięciu **Rozłącz** ustawia flagę `audeze_block_autoconnect = true` i w razie automatycznego połączenia słuchawek (np. po włączeniu boxa) natychmiast je rozłącza, dopóki użytkownik sam nie kliknie **Połącz**.
- `src/pl/mibox/kottv/BluetoothHelper.java` — odblokowanie ukrytych API (`VMRuntime.setHiddenApiExemptions("L")`) i obsługa `BluetoothA2dp` / `BluetoothHeadset` (`connect`, `disconnect`, `setConnectionPolicy`, `removeBond`, `getBatteryLevel`).
- `src/pl/mibox/kottv/AppRepository.java` — pobieranie listy aplikacji TV/Launcher, zapisywanie kolejności, historia `UsageStatsManager` i czyszczenie procesów w tle (`killBackgroundProcesses`).

### Mapowanie grafik kota (`/files/antigravity/mibox/kot/` → `res/drawable-nodpi/`):
| Oryginalny plik w `kot/` | Plik w APK (`res/drawable-nodpi/`) | Gdzie użyty |
|---|---|---|
| `stickers_uuid_b69a9aef-fdd2-4a00-b85c-1ab4d15177af.png` | `cat_hover.png` | Prawy dolny róg aktualnie zaznaczonego kafelka aplikacji |
| `stickers_uuid_5e036482-de3c-4514-9029-70db3ed82368.png` | `cat_click.png` | Zamiana kafelka na 2s podczas uruchamiania klikniętej aplikacji |
| `stickers_uuid_b6c693e8-14ca-4e2e-9215-2adc01c096f3.png` | `cat_header.png` | Nagłówek ekranu głównego `FagotTv`, boczny panel BT, ikona apki |
| `stickers_uuid_77f3c9ce-7cd3-4740-bfc4-a39014d5c4d5.png` | `cat_watch_next.png` | Nagłówek sekcji „Kontynuuj oglądanie” |
| `stickers_uuid_9034d49a-d1e0-4a60-85a3-074aa03c49db.png` | `cat_clean.png` | Przyciski i powiadomienia „Zamknij wszystkie aplikacje / Clean RAM” |
| `stickers_uuid_5d0ff14f-cfc2-4b3f-886a-3b08ef31169b.png` | `cat_overlay.png` | Nagłówek szybkiego menu `APPS` oraz kafelek „Dodaj / Ukryj” |
| `stickers_uuid_0560c8e4-0856-4786-99c6-f19fa2478cec.png` | `cat_spin.png` | Obracająca się 360° (1 obr. / 4 s, GPU hardware layer) naklejka w górnym pasku `HomeActivity` |
| *(wygenerowany z `cat_header.png`)* | `cat_header_santa.png` | Fagot w czapeczce Mikołaja w nagłówku ekranu głównego i bocznego panelu BT |
