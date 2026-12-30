# SK55 Design Studio (Android · v0.1.3-debug)

Standalone **Kotlin + Jetpack Compose** companion app for the **Kalobee SK55** (`360×360` round smartwatch), built by **Manoj Kumar Das** using **Antigravity**.

## What's Included in v0.1.0-debug
- **Real BLE Protocol Engine (`ble/`)**:
  - `Crc16.kt`: exact `CRC-16/XMODEM` (`0x0000`) & `CRC-16/CCITT-FALSE` (`0xFFFF`).
  - `RcspProtocol.kt`: JieLi RCSP `0xAE00` framing (`FE DC BA ... EF`), fragmented notification parser, 10-step upload command builders, and custom NUS `6e40ab01` time-sync / Find My SK55 packets.
  - `WotaEncoder.kt`: compiles any `360×360` bitmap (+ `180×180` preview) into a `wotaXXXX` watch-face binary using exact **8×8 odd-row snake-scan tiled RLE** (`RGB565_LE` + `ARGB8565`).
  - `Sk55BleManager.kt`: auto-scan/connect to `SK55` / `35:5A:9A:10:5C:2F`, live TX/RX hex **BLE Debug Console**, and safe **Demo Simulation** fallback when the watch is out of range.
- **Native 360×360 Watch Face Renderer (`render/WatchFaceRenderer.kt`)**:
  - **34 bundled OFL fonts** (`res/font/`), including **Great Vibes**, **Dancing Script**, **Playfair Display**, **Orbitron**, **DSEG7/14**, **Oxanium**, and **Rajdhani**.
  - **13 HD clean-extracted backgrounds** (`res/drawable-nodpi/bg_*_360.webp`).
  - **Express Loop 60** daylight railway with 6-carriage train & classic cursive font, plus bright light faces (**Ivory Heritage**, **Azure Daybreak** with dual BAT/HR speedometer gauges, **Glacier Mint**), **Cottage Horizon** live scene, and category dials.
- **5-Tab Compose UI (`ui/`)**:
  - **Faces (Landing):** Hero SK55 preview (no Bat/Steps sliders), `All` → `Favorites` ordering, search, 2-column grid.
  - **Replicate:** Upload any Analog/Hybrid/Digital face image (or try 3 built-in samples), progress-bar-only extraction, side-by-side preview, Delete / Re-Extract (max 2), **Customize Specific Watch Part** (including **Background** color/Dark-Light/scale & **Watch Hands** style/tint/second-hand toggle), segmented bar / speedometer / percentage / none modes, and persistent extracted asset library.
  - **Studio:** Custom dial designer with photo background upload, 34 fonts, and auto-deduped 4-edge complications.
  - **Health:** Day / Week / Month charts with X-axis dates, editable daily step target, 12:00 midnight auto-reset, and CSV export/share.
  - **SK55:** 5 colour themes (**Clean Light** default, **Royal Indigo**, **Sage Botanical**, **Sunset Amber**, optional **Midnight Dark**), Watch Identity (**Find My SK55** only, no Remote Shutter), live **BLE Debug Console**, Location Weather & Sun Times, Samsung/Huawei comparison table, and **About SK55 Studio**.

## Build & Install
```bash
gradle --no-daemon testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Debugging Checklist on Real Kalobee SK55 (vivo X200 Pro)
1. Install `SK55Studio-v0.1.0-debug.apk` (allow installing from unknown sources if prompted).
2. Open **SK55 → BLE Debug Console → Scan SK55** and grant Nearby Devices (Bluetooth) permissions.
3. Confirm the discovered `0xAE00` TX/RX characteristic UUIDs match your watch (if RDFit uses non-standard UUIDs under `0xAE00`, the manager already falls back to the first `WRITE_NO_RESPONSE` / `NOTIFY` characteristics).
4. Push a simple watch face (e.g. **Glacier Mint** or **Express Loop 60**) and note any `RX op=...` lines or timeout messages in the **BLE Debug Console**.
5. Share a screenshot of the **BLE Debug Console** log so we can fine-tune exact packet timing, MTU chunk size, or UUIDs for v0.2!

## Known v0.1 Limitations
- Custom & replicated watch faces are kept in memory for the session (favorites, extracted library, theme, step goal, and midnight reset persist in `SharedPreferences`); full JSON/photo persistence across app restarts is planned for v0.2.
- Live hardware sensor pull (steps/HR/battery) over `ED 60` NUS notifications is logged as hex for inspection so we can verify exact byte offsets against your vivo X200 Pro + SK55 first.
- Real-time weather currently uses city preset temperatures with accurate local sunrise/sunset solar math; live Open-Meteo API sync can be added in v0.2.
