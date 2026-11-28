# RPGForge

**Multi-Engine Android RPG Launcher & Live Runtime** — designed with Material Design 3 on Pure AMOLED Black (`#000000`).

- **Author & Developer:** ZhuFyer ([@zhufyer](https://github.com/zhufyer))
- **Package ID:** `com.rpgforge.app`
- **Current Version:** `2.1.0` (`versionCode 12`)

---

## Key Features

- **Multi-Engine Architecture (Engine-First Tree Settings)**
  - **RPG Maker (Active — All 7 Generations):**
    - **MV & MZ (`WebRuntime Core`):** Isolated per-game HTTPS VFS (`CaseInsensitiveVfs` for files & directories, Unicode NFC/NFD normalization, cross-codec audio fallback), complete Node.js/NW.js runtime shim (`Buffer`, `path.posix` trailing-slash fidelity, `fs`/`fs.promises`, `process`, `nw`), Plugin Error Guard with circuit breaker, Missing Asset Guard, Force Canvas 2D fallback, and live cheats bridge.
    - **XP / VX / VX Ace (`mkxp-z Core`):** Isolated `:engine_rgss` process, Win32API Ruby shim, and RTP ZIP manager.
    - **2000 / 2003 (`EasyRPG Core`):** Isolated `:engine_easyrpg` process, auto-encoding, and RTP ZIP manager.
  - **Godot Engine (Planned):** Reserved engine branch for future Godot 3/4 Android PCK runner.
  - **Ren'Py Engine (Planned):** Reserved engine branch for future Python 3 / SDL2 visual novel runner.
- **Direct-Touch & Controls**
  - Single-finger direct-touch mouse pointer & drag at the exact fingertip (no visible cursor clutter).
  - 2-finger tap anywhere for Back / Right-Click with zero stray left-clicks.
  - Per-game customizable virtual gamepad (drag, resize, add/delete PC keys) + toggleable Visual Keyboard (QWERTY + F1–F12).
  - Transparent right-corner floating gamepad button with step-by-step popup (`Audio`, `Cheats`, `Compatibility`, `Rotation`, `Restart`, `Exit`).
- **Live Cheats & Real-Time Editing**
  - Edit Gold, Actor stats/levels, Items/Weapons/Armors, Switches, Variables (with lock), Teleport, and live JavaScript console evaluation directly on the running game.
- **Clean AMOLED Library**
  - Automatic Windows PE (`.exe`) `RT_ICON` & `.ico` icon extraction.
  - Smart RPG folder scanner with highlighted RPG-folder badges, Home Screen shortcuts with each game's real icon, long-press management dialog, and optional on-disk folder deletion.

---

## Verification

- **Playwright Chromium Runtime QA Suite (`tests/runtime_qa_suite.mjs`):** 8/8 automated tests covering `Buffer`/`fs`/`path.posix`/`DKTools_Localization`, PIXI GPU clamp, Error Guard circuit breaker, Direct-Touch 1-finger & 2-finger gestures, and Live Cheats.
- **JVM Unit Tests (`BinaryIconExtractorTest.kt`):** 3/3 JUnit tests verifying Windows `.ico` and PE32/PE32+ `.exe` `RT_ICON` extraction.

---

## License

**Proprietary — Personal Use Only (All Rights Reserved).**

Copyright © 2026 **ZhuFyer ([@zhufyer](https://github.com/zhufyer))**.

You are strictly permitted **only to install and use** unmodified official builds of RPGForge for personal use. Copying, modifying, redistributing, reverse-engineering, or creating derivative works from any part of this repository is strictly prohibited. See [`LICENSE`](./LICENSE) for full legal terms.
