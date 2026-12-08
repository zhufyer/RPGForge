## RPGForge v1.3.2 — the Godot modules install again

### What was wrong in v1.3.1
The three v1.3.1 APKs were **never signed**. The build silently skipped the signing
config (the `signing/` folder was missing from the CI checkout), so `assembleRelease`
produced APKs with no v1 `META-INF` signature and no APK Signature Scheme v2/v3
block. Android rejects such packages, which is why the Godot modules refused to
install.

### Fix
- The release key is part of the repository again (`signing/debug.keystore`).
- Both companion modules and the app are signed at build time (v1 + v2 + v3).
- The pipeline now fails if the key is missing (`-PrequireSigning=true`) or if any
  produced APK has no v2/v3 signature block — verified inside the workflow.

### Also included (from v1.3.1)
- Godot 4 module runs **Godot 4.7.2** built from source with
  `disable_path_overrides=no`, so external `.pck` / `project.godot` folders load
  again instead of aborting with *"Unable to setup the Godot engine"*.
- `--use_apk_expansion` restored for Godot 4, Godot 3 pinned to 3.6.3 (`Auto` driver).

### Versions
| file | versionCode |
|---|---|
| `RPGForge-v1.3.2.apk` | 119 |
| `RPGForge-Godot4-v1.3.2.apk` | 105 |
| `RPGForge-Godot3-v1.3.2.apk` | 104 |

Upgrade in place — same signing key, no uninstall needed. If a broken v1.3.1 module
is installed, Android will only accept a package with an equal or higher versionCode,
which is satisfied (104→105, 103→104).
