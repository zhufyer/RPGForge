# RPGForge v1.4.0

**Storage, cheats and translation patches.**

## New: one RPGForge folder for everything

```
/storage/emulated/0/RPGForge/
  Saves/<Game Name>/     ← every engine writes its saves here
  Patches/<Game Name>/   ← extracted game text + your Persian patch
  Games/<Game Name>/     ← games unpacked from a ZIP, one folder each
```

* Saves are redirected to `RPGForge/Saves/<Game>` for Ren'Py, RPG Maker MV/MZ,
  RGSS (XP/VX/VX Ace), EasyRPG and Godot. Nothing is written to a hashed or
  engine-private folder any more.
* ZIP import always extracts into `RPGForge/Games/<Game>`, and a single wrapper folder
  inside the archive is flattened so the game is not nested one level deep.
* Settings shows the real root path and whether public storage is granted.

## New: Persian patch pipeline for RPG Maker

`Game menu → Persian Patch / Translation`:

1. **Extract game data** – walks `data/*.json` and writes
   `RPGForge/Patches/<Game>/strings.json` (key = `file::/json/pointer`).
2. Translate the values and save as `strings.fa.json` in the same folder.
3. **Apply patch** – writes patched copies into `patch/` and the runtime serves them
   from there (`data/…` is overridden per file). The original game files are untouched,
   and **Remove patch** restores the originals.

## Cheat engine

* The cheat panel is now single-entry: one cheat tab, opened from the menu, docked to
  the **top-left** of the screen.
* The floating GG button is smaller, positioned top-left, and can be hidden; the
  preference is remembered.
* Search no longer fails silently: when the native scanner is unavailable the app falls
  back to a Kotlin `/proc/self/mem` scanner and reports the exact reason in the status
  line instead of doing nothing.
* Quick toggles now state that they need the engine bridge; raw RAM editing works on
  every engine via Search.

## Fixes

* Removing a game now really deletes its folder recursively (with a safety net that can
  never delete a storage root) and only drops the library entry when the files are
  actually gone. Saves are removed together with the game.
* Module downloads no longer get blocked by a stale checksum pin; the APK signature is
  still verified before install.
* Godot `user://` data is seeded from and collected back into `RPGForge/Saves/<Game>`.

## Versions

| APK | versionCode |
|---|---|
| RPGForge-v1.4.0.apk | 121 |
| RPGForge-Godot4-v1.4.0.apk | 107 |
| RPGForge-Godot3-v1.4.0.apk | 106 |

## Known limitation

Godot's built-in video player only decodes **Ogg Theora**. MP4/H.264 cutscenes in Godot
games are rejected by the engine itself (Godot cannot ship an H.264 decoder for patent
reasons), which is what produces the "Video timed out" screen. Re-encoding the movie to
`.ogv` is the only in-engine fix; a GDExtension-based decoder is the tracked follow-up.
