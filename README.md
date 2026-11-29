<p align="center">
  <img src="assets/banner-rpgforge.svg" alt="RPGForge" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/zhufyer/RPGForge/releases/tag/v1.0.0">
    <img src="https://img.shields.io/badge/Release-v1.0.0-22D3EE?style=for-the-badge&logo=android&logoColor=white&labelColor=0B1322" alt="Release v1.0.0" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-38BDF8?style=for-the-badge&labelColor=0B1322" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Arch-ARM64%20%7C%20ARMv7-478CBF?style=for-the-badge&labelColor=0B1322" alt="ARM64 / ARMv7" />
</p>

**RPGForge** is an Android game launcher and runtime hub for playing PC RPGs, visual novels, and indie titles directly from your device storage. Add your game folders, and RPGForge automatically identifies the engine, extracts artwork, and prepares the right module.

---

## Supported Engines

| Icon | Module | Games Supported | Delivery |
| :---: | :--- | :--- | :--- |
| <img src="assets/icon-module-rpgmaker.svg" width="52" alt="RPG Maker" /> | **RPG Maker** | RPG Maker 2000, 2003, XP, VX, VX Ace, MV, MZ | In-app module |
| <img src="assets/icon-module-renpy8.svg" width="52" alt="Ren'Py 8" /> | **Ren'Py 8** | Ren'Py 8.x visual novels (Python 3) | In-app module |
| <img src="assets/icon-module-renpy7.svg" width="52" alt="Ren'Py 7" /> | **Ren'Py 7** | Ren'Py 7.x visual novels (Python 2) | In-app module |
| <img src="assets/icon-module-godot4.svg" width="52" alt="Godot 4" /> | **Godot 4** | Godot 4.x games (`.pck`, embedded `.exe`, `project.godot`) | Companion APK |
| <img src="assets/icon-module-godot3.svg" width="52" alt="Godot 3" /> | **Godot 3** | Godot 3.x games (`.pck`, embedded `.exe`, `project.godot`) | Companion APK |

---

## Highlights

- **Automatic Detection** — Recognizes RPG Maker, Ren'Py 7/8, and Godot 3/4 games on sight, pulling titles and cover icons directly from your game files.
- **Modular Runtimes** — Download only the engine modules you actually play. RPG Maker and Ren'Py modules install inside the app; Godot 4 and Godot 3 install as dedicated companion modules.
- **In-Game Controls & Overlay** — Draggable floating menu, virtual quick keys, renderer switching (Vulkan / OpenGL ES), cheats for RPG Maker, and clean fullscreen gameplay.
- **Pure AMOLED Interface** — Fast dark library with grid and list layouts, per-engine filtering, cover art customization, and instant folder browsing.

---

## Getting Started

1. Download **`RPGForge-v1.0.0.apk`** from the [Releases](https://github.com/zhufyer/RPGForge/releases/tag/v1.0.0) page and install it on your Android device.
2. Open **RPGForge** and grant storage access so the app can read your PC game folders.
3. Tap **+** to pick a game folder or scan a directory.
4. Tap **Play** — if an engine module isn't installed yet, RPGForge downloads and sets it up automatically.

---

<p align="center">
  <img src="assets/logo-rpgforge.svg" width="48" alt="RPGForge Logo" /><br/>
  <sub>RPGForge v1.0.0 · <a href="LICENSE">License</a></sub>
</p>
