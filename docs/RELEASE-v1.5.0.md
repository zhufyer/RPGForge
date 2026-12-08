# RPGForge v1.5.0 — RPG Maker runtime correctness

**Focus:** the three defects that made MV/MZ games "not work", each fixed at its real root
cause, each covered by a test that runs against the upstream engine sources.

| Artifact | versionCode | sha256 |
|---|---|---|
| `RPGForge-v1.5.0.apk` | 122 | `ebb4ea23efab5820f9fac8440b4e040867bb5c35f4e433bbafa537f06affd40b` |
| `RPGForge-Godot4-v1.5.0.apk` | 108 | `a619621a0a832c9a6fed6dd30c621db93e991def903040177a35ece35811eb8c` |
| `RPGForge-Godot3-v1.5.0.apk` | 107 | `90599c2ff0690bce0ecdf6322af4c93363a5fbb5461c675699a66217ace5c482` |

---

## 1. Encrypted assets — the decryption was implemented wrongly

**What the engine really does.** `rpg_core/Decrypter.js` (MV) and `Utils.decryptArrayBuffer`
(MZ) do not swap a header for a PNG signature. The on-disk layout is:

```
bytes  0..15   "RPGMV" + 00 03 01 00 00 00 00 00      (16-byte signature)
bytes 16..31   first 16 payload bytes, XORed with System.json's encryptionKey
bytes 32..     the rest of the real file, untouched
```

The previous code assumed a 16-byte header replacement and never XORed the second block.

**The trap we avoided.** MV rewrites `.png` → `.rpgmvp` itself
(`Decrypter.extToEncryptExt`) and MZ requests `url + "_"` (`Bitmap._startDecrypting`), then
decrypts the response in JavaScript. Serving pre-decrypted bytes for those requests makes the
engine throw `Header is wrong` / `Decryption error` — strictly worse than a broken image. So:

| Request | Served as | Why |
|---|---|---|
| `img/x.rpgmvp`, `img/x.png_`, `audio/x.rpgmvo`, … | **byte-identical** | the engine decrypts it |
| `img/x.png` whose bytes carry the signature | **decrypted, signature stripped** | this request only happens when the engine will *not* decrypt (`hasEncryptedImages:false`, de-obfuscated build, plugin replacing `Bitmap`; MZ even spends a round trip in `Utils.effectCheck()` proving such files are "not encrypted") |

The signature check makes both branches safe: an unencrypted file passes through untouched.

Tests (`tests/rpgmtest/verify_crypto.py`, 42 assertions): round-trips PNG/OGG/M4A through the
router **and then through a port of the engine's own `decryptArrayBuffer`**, plus the negative
cases — wrong key, missing key, truncated file, plain file with an encrypted name, and a
regression test asserting that stripping the header on an encrypted-name request *breaks* the
engine.

## 2. `TypeError … (reading 'length')` froze the game

`SceneManager.catchException` calls `SceneManager.printError` and then **`SceneManager.stop()`**.
The first uncaught plugin exception therefore kills the frame loop permanently: the last frame
stays on screen — black, or a title drawn with raw rectangles — with an error string painted
over it. That is exactly the reported screenshot.

The bridge now replaces that handler:

1. records the fault and **attributes it to a plugin** (stack frame + `$plugins` order), e.g.
   `plugin 'SomeSuspiciousPlugin' raised it (plugins.js line 812)`;
2. still paints the error — nothing is hidden;
3. shields only *benign, transient* errors, and logs every shield as `GUARD`;
4. **never calls `stop()`** — the loop keeps running;
5. retries `SceneManager.goto(Scene_Title)` when `Scene_Boot` never became ready;
6. after 40 consecutive faults logs "the game is likely incompatible: <plugin>".

Tests (`tests/rpgmtest/scene_recovery.test.js`, 11 assertions in jsdom): loop alive, engine not
stopped, error painted, culprit named, storm flagged, ring buffer capped, `Scene_Boot` retry.

## 3. `System.json` without an `advanced` block aborted the boot

MZ `Scene_Boot.loadGameFonts()` reads `$dataSystem.advanced.mainFontFilename` with no guard,
and `setEncryptionInfo()` reads `hasEncryptedImages` / `hasEncryptedAudio` / `encryptionKey`.
A `System.json` written by an older MZ build or round-tripped through a converter/deploy tool
often has no `advanced` object → bare `TypeError`, black screen, no hint.

`System.json` is normalised on the way out (MZ only): missing `advanced` /
`mainFontFilename` / `numberFontFilename` / `fallbackFonts` / `fontSize` and the encryption
flags are filled with engine-compatible defaults, and each insertion is logged
(`advanced:block-missing`, `encryptionKey:missing`, …) instead of being invented silently.
MV output is left untouched.

## 4. Strict mode — no more silent substitution

Per-game switch in the in-game panel (Controls tab):

- **off** (default): a missing image becomes a 1×1 transparent PNG, a missing sound a silent
  WAV, and benign plugin exceptions are shielded. Convenient — and the reason "it runs but
  nothing shows" was so hard to explain.
- **on**: no substitution, no shielding. A missing asset is a real 404 in the log, an
  exception is a real error with the culprit plugin named.

`WebCompatOptions.strict` is the single flag; the activity persists it in
`rpgforge_compat_prefs` per game and forces both guards off when it is set.

## 5. UI

- Panel docks to the **left** edge, narrower (58 %, max 440 dp), rounded right edge, compact
  118 dp rail — closer to a game overlay and less like a settings page.
- **Measured telemetry strip**: FPS / CPU / MEM / TEMP. `PerformanceMonitor` reads
  `/proc/self/stat` deltas (normalised by core count), PSS memory, battery temperature and
  thermal status. Values the platform does not expose show `—`; nothing is faked.
- Game-supplied strings (game title, engine label — often CJK or Persian) now render with the
  system font family, so they no longer appear as tofu: Plus Jakarta Sans has no CJK glyphs
  and no public way to concatenate two families in this Compose version.

## 6. CI

The Godot template cache was keyed on `hashFiles('.github/workflows/build-apk.yml')`, so any
edit — a version bump, even a comment — invalidated a 1.1 GB cache and triggered a full
template compile (4+ hours). The key now depends on the engine version only (2-minute hit).

---

### Still open

- **Videos in Godot games** remain unsupported by the engine (Ogg Theora only); unchanged from
  v1.4.0, still needs a GDExtension decoder or an `.ogv` transcode.
- Strict mode currently covers the web (MV/MZ/HTML5) runtime. Ren'Py, RGSS and the Godot
  modules keep their existing behaviour in this build.
- The three fixes above are verified against the engine sources and in jsdom, not yet on a
  device with the user's own games — that is the next check.
