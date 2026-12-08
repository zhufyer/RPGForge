## RPGForge v1.3.1

### Fixed — Godot 4 module aborting with *"Unable to setup the Godot engine!"*

The Godot 4 companion (`com.rpgforge.module.godot4`) shipped the **Godot 4.7.2**
runtime. Since 4.6 the official Android export templates are compiled with
`disable_path_overrides=yes`, and `Main::setup()` then aborts:

```
--main-pack is attempting to load from outside of the executable, but this
Godot binary was compiled without support for path overrides. Aborting.
```

That kills **every** launch of an external `.pck`, which is why it failed for
almost every Godot game.

- The Godot 4 module now embeds **Godot 4.5.2**, the newest official Android AAR
  that still accepts an external pack (verified: 0 `disable_path_overrides`
  abort strings in `libgodot_android.so`).
- Restored `--use_apk_expansion` for Godot 4 launches so `/sdcard` packs are read
  through `FileAccessUnix` instead of being copied into `assets/`.
- Packs exported with Godot 4.6+ now fail fast with a clear dialog instead of an
  engine abort (those templates refuse external packs by design).
- Removed `--debug-collisions` / `--debug-navigation` from the cheat args (they do
  not exist in release templates).
- Godot 3 module: video driver is optional again (`Auto`), engine pinned to 3.6.3.
- Android < 11: legacy external-storage permission is requested up front.

### Install / upgrade
Uninstall is **not** required — all APKs are still signed with the same key.

1. `RPGForge-v1.3.1.apk` (main app, `versionCode 118`)
2. `RPGForge-Godot4-v1.3.1.apk` (Godot 4 module, `versionCode 104`)
3. `RPGForge-Godot3-v1.3.1.apk` (Godot 3 module, `versionCode 103`)

`SHA256SUMS.txt` is attached for verification.
