# RPGForge

**RPGForge** is a multi-engine Android game player and library launcher built with **Kotlin**, **Jetpack Compose**, **Material 3 Pure AMOLED (`#000000`)**, **JNI/C++**, and native **Ren'Py 7 & 8 (RAPT)** companion cores.

It runs **RPG Maker MV, MZ, XP, VX, VX Ace, 2000, and 2003** as well as **Ren'Py 7.x and Ren'Py 8.x** visual novels directly from device storage — with ultra-fast 2-phase directory browsing, lazy zero-walk VFS boot, live in-game cheats, automated game/icon detection, and an engine-first architecture ready for future engines like Godot.

## Key Features

- **Ultra-Fast Browsing, Scanning & Instant Boot (v2.2.0)**
  - **2-Phase Storage Browser**: Opens folders in under 15ms (zero blocking spinner), remembers your last visited folder, includes a live instant filter bar, and streams Gamepad-Folder badges asynchronously with automatic cancellation.
  - **Lazy Per-Directory VFS**: Eliminates blocking full-folder walks at MV/MZ launch — boots 10,000+ file RPG Maker games instantly while preserving case-insensitive resolution, directory lookups, and `.m4a ↔ .ogg` audio fallback.
  - **Smart Multi-Engine Scanner**: Single-syscall directory maps, `lastModified`-cached fingerprinting, early-exit nested scanning, and expanded media/system directory exclusions (`DCIM`, `Pictures`, `WhatsApp`, `Telegram`, `MIUI`, etc.).
- **Ren'Py 7.x & Ren'Py 8.x Native Support (v2.2.0)**
  - Auto-detects Ren'Py 8 (Python 3.9+) vs. Ren'Py 7 (Python 2.7) from `lib/py3-*` / `lib/py2-*` / `renpy/__init__.py`, extracts titles from `game/options.rpy`, reads `RPA-2.0` / `RPA-3.0` archive headers, and pulls `window_icon.png` / `icon.ico` / `.exe` icons.
  - Ships two reproducible official-RAPT companion plugin APKs (`plugins/renpy/`): **`RPGForge-RenPy8-Plugin.apk`** (Ren'Py 8.3.6 / Python 3.9) and **`RPGForge-RenPy7-Plugin.apk`** (Ren'Py 7.7.1 / Python 2.7), with renderer selection (`Auto` / `GLES2` / `ANGLE`), hardware video decoding, developer console/cheats, and per-game isolated saves.
- **RPG Maker MV & MZ WebView Engine**
  - Custom `CaseInsensitiveVfs` and `WebViewAssetLoader` (case-insensitive paths, directory resolution, `.m4a ↔ .ogg` audio fallback, missing asset guards).
  - Full NW.js / Node.js `fs` & `path` shim (`rpgforge_shim.js` + `NwjsNodeBridge.kt`) supporting `DKTools`, `DKTools_Localization`, `StorageManager`, and community plugins.
  - Rate-limited exception guard, PIXI texture clamp, Canvas 2D fallback, customizable virtual gamepad, and live Cheat Engine (God Mode, Gold, Speed, Max Level/Stats, Walk Through Walls).
- **RPG Maker XP / VX / VX Ace & 2000 / 2003**
  - Isolated processes (`:engine_web`, `:engine_rgss`, `:engine_easyrpg`, `:engine_renpy`) with RTP package manager and native PE/ICO binary icon extraction (`BinaryIconExtractor.kt`).
- **Material 3 Pure AMOLED UI**
  - True `#000000` AMOLED canvas, English LTR, 3-column / 2-column / List library views, top-bar Settings tree (`Settings -> Engines -> RPG Maker / Ren'Py / Godot`), and Gamepad-highlighted folder browser.

## Repository Structure

```text
RPGForge/
├── app/
│   ├── src/main/
│   │   ├── assets/runtime/rpgforge_shim.js      # MV/MZ NW.js & Node.js runtime shim
│   │   ├── cpp/                                 # Native JNI / RGSS & EasyRPG bridge
│   │   ├── java/com/rpgforge/app/
│   │   │   ├── core/                            # Models, fast GameDetector, RpaArchiveReader, PE/ICO extractor, Room DB
│   │   │   ├── engine/                          # Isolated Web (MV/MZ), RGSS, EasyRPG & Ren'Py 7/8 bridges
│   │   │   └── ui/                              # Compose Pure AMOLED UI, 2-phase StorageBrowser, Settings tree
│   │   └── res/
│   └── src/test/                                # JUnit unit tests (BinaryIconExtractorTest, RenpyAndFastDetectorTest)
├── plugins/renpy/                               # Official-RAPT Ren'Py 8.3.6 & 7.7.1 companion plugin source & builder
├── tests/runtime_qa_suite.mjs                   # Playwright Chromium MV/MZ runtime QA suite (8/8)
├── LICENSE                                      # Proprietary — Personal Use Only
└── README.md
```

## Building

Requires **JDK 17**, **Android SDK (API 35)**, **Android NDK 27.2.12479018**, and **Gradle 8.11+**:

```bash
# Main RPGForge APK
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug

# Ren'Py 8.3.6 & Ren'Py 7.7.1 Companion Plugin APKs
python3 plugins/renpy/build_renpy_plugins.py renpy8 renpy7
```

## Verification

- **JUnit**: 6/6 passing (`BinaryIconExtractorTest` 3/3 + `RenpyAndFastDetectorTest` 3/3)
- **Playwright Chromium QA (`tests/runtime_qa_suite.mjs`)**: 8/8 passing (0 console/runtime errors)
- **APK Signatures**: Verified via `apksigner verify` (APK Signature Scheme v2) across `RPGForge-v2.2.0.apk`, `RPGForge-RenPy8-Plugin.apk`, and `RPGForge-RenPy7-Plugin.apk`

## License

Copyright (c) 2026 ZhuFyer (@zhufyer). All rights reserved.

This project is licensed for **personal, non-commercial use only**. Redistribution, modification, or commercial use without prior written permission from the copyright holder is prohibited. See [LICENSE](LICENSE) for full terms.
