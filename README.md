<p align="center">
  <img src="assets/banner-rpgforge.svg" alt="RPGForge — Android Multi-Engine Runtime Hub" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/zhufyer/RPGForge/releases/download/v1.0.0/RPGForge-v1.0.0.apk">
    <img src="https://img.shields.io/badge/DOWNLOAD-RPGFORGE%20v1.0.0-FFFFFF?style=for-the-badge&logo=android&logoColor=060609&labelColor=14141C" alt="Download RPGForge v1.0.0" />
  </a>
  <img src="https://img.shields.io/badge/ANDROID-8.0%2B-D4D4DE?style=for-the-badge&labelColor=0A0A0F" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/ARCH-ARM64%20%2F%2F%20ARMV7-A6A6B4?style=for-the-badge&labelColor=0A0A0F" alt="ARM64 // ARMv7" />
  <img src="https://img.shields.io/badge/UI-MONOCHROME%20FACETED-8E8E9C?style=for-the-badge&labelColor=0A0A0F" alt="Monochrome Faceted UI" />
</p>

<p align="center">
  <strong>RPGForge</strong> is a modular Android launcher and native runtime hub built for playing PC RPGs, visual novels, and indie titles directly from device storage — crafted with a razor-sharp, chamfered monochrome interface and on-demand engine modules.
</p>

<p align="center">
  <img src="assets/divider-blade.svg" alt="" width="100%" />
</p>

## `//` SUPPORTED ENGINES

| Crest | Module | Supported Titles & Formats | Delivery |
| :---: | :--- | :--- | :--- |
| <img src="assets/icon-module-rpgmaker.svg" width="52" alt="RPG Maker" /> | **RPG Maker** | RPG Maker **2000 / 2003 / XP / VX / VX Ace / MV / MZ** + packed **Enigma Virtual Box (EVB)** & **NW.js `.exe`** auto-unpacker | In-app module |
| <img src="assets/icon-module-renpy8.svg" width="52" alt="Ren'Py 8" /> | **Ren'Py 8** | **Ren'Py 8.5.x** visual novels (Python 3, GLES2, Live2D, `.rpa` archives) | In-app module |
| <img src="assets/icon-module-renpy7.svg" width="52" alt="Ren'Py 7" /> | **Ren'Py 7** | **Ren'Py 7.7.x** visual novels (Python 2, GLES2, `.rpa` archives) | In-app module |
| <img src="assets/icon-module-godot4.svg" width="52" alt="Godot 4" /> | **Godot 4** | **Godot 4.7.2** native titles (`.pck`, embedded `.exe`, `project.godot`) | Companion APK |
| <img src="assets/icon-module-godot3.svg" width="52" alt="Godot 3" /> | **Godot 3** | **Godot 3.6.3** native titles (`.pck`, embedded `.exe`, `project.godot`) | Companion APK |

<p align="center">
  <img src="assets/divider-blade.svg" alt="" width="100%" />
</p>

## `//` KEY ARCHITECTURE

| Pillar | Capabilities |
| :--- | :--- |
| **Zero-Config Detection** | Auto-scans directories or individual files (`.exe`, `.pck`, `index.html`, `.rpa`, `project.godot`), extracts titles and cover artwork, and auto-unpacks single-file **EVB** & **NW.js** executables on device. |
| **Modular Core Delivery** | Lightweight main APK with on-demand engine downloads verified by **SHA-256** (`RPG Maker`, `Ren'Py 8/7` inside the app; `Godot 4/3` as signed companion runtimes). |
| **Universal In-Game Overlay & Cheats** | Draggable hexagonal **RF** handle, live **Cheat Engine** across **RPG Maker**, **Ren'Py** (Python variable inspector & console), and **Godot 3/4** (save editor, speed, flags & live memory), customizable hexagonal virtual gamepad, and audio/rotation controls. |
| **Faceted Monochrome Design** | Pure `#060609` obsidian AMOLED canvas with 45° chamfered cards, specular bevel borders, isometric hexagonal vector crests, bundled **Plus Jakarta Sans** & **JetBrains Mono** Google Fonts, and Material SVG icons. |

<p align="center">
  <img src="assets/divider-blade.svg" alt="" width="100%" />
</p>

## `//` QUICK START

1. **Install** — Download **`RPGForge-v1.0.0.apk`** from [Releases](https://github.com/zhufyer/RPGForge/releases/tag/v1.0.0) and install on Android 8.0+.
2. **Grant Storage** — Allow All Files Access so RPGForge can scan folders and isolate saves cleanly.
3. **Import Games** — Tap **AUTO-SCAN** or **IMPORT** to register any RPG Maker, Ren'Py, or Godot project (including packed `.exe` packages).
4. **Launch** — Tap any game tile; if its engine module isn't installed yet, RPGForge downloads, verifies, and launches automatically.

---

<p align="center">
  <img src="assets/logo-rpgforge.svg" width="56" alt="RPGForge Isometric Hex Emblem" /><br/>
  <sub><strong>RPGFORGE</strong> · v1.0.0 · <a href="https://github.com/zhufyer/RPGForge/releases/tag/v1.0.0">Releases</a> · <a href="LICENSE">License</a></sub>
</p>
