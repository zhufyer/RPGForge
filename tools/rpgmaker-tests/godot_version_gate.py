#!/usr/bin/env python3
"""
Godot 4 module version gate — regression test.

The bug this pins down: `TC.pck` was exported with Godot 4.6.2 and the module refused it,
announcing "this module embeds the Godot 4.5.2 runtime". The APK actually contained a custom
4.7.2 template; the ordinary 4.5.2 label only appeared because the build fell back to the
official AAR (or because the installed module was an older build).

Two properties matter:
  1. the gate itself must not invent a limit on a runtime that has none;
  2. a *fallback* build must never silently claim to be the custom one.

This is a port of
  plugins/godot4-module/module/.../GodotPackExtractor.kt :: isOverLimit
  plugins/godot4-module/module/build.gradle.kts      :: engineLabel / maxMinor / unrestricted
so the logic can be exercised here without an Android toolchain.
"""
import sys

results = []

def check(name, ok, detail=""):
    results.append(ok)
    print(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f"  — {detail}" if detail else ""))

# ---- port of the Kotlin gate ----
def is_over_limit(pack_major: int, pack_minor: int, max_minor: int) -> bool:
    if pack_major > 4:
        return True
    if pack_major == 4:
        return pack_minor > max_minor
    return False

def decide(pack_major, pack_minor, label, max_minor, unrestricted):
    """what the extractor does: (allowed, dialog_or_none)"""
    over = is_over_limit(pack_major, pack_minor, max_minor)
    if not over:
        return True, None
    if unrestricted:
        return True, None          # warn in log, engine gets the final word
    return False, f"Godot {pack_major}.{pack_minor} Game Not Supported (module embeds {label})"

# ---- the shipping configuration ----
CUSTOM = ("4.7.2", 7, True)        # CI: our template built with disable_path_overrides=no
OFFICIAL = ("4.5.2", 5, False)     # fallback: official AAR, engine itself refuses >4.5

print("-- A. the reported game: TC.pck exported with Godot 4.6.2 --")
ok, dialog = decide(4, 6, *CUSTOM)
check("4.6.2 pack runs on the custom 4.7.2 runtime", ok and dialog is None, "no dialog")

print("\n-- B. the gate itself --")
for (maj, mnr, want) in [(3, 6, False), (4, 0, False), (4, 4, False), (4, 5, False),
                         (4, 6, False), (4, 7, False), (4, 8, True), (5, 0, True)]:
    got = is_over_limit(maj, mnr, 7)
    check(f"4.{mnr} vs maxMinor 7 -> overLimit={want}", got == want)
check("3.x is never over the limit (routed to the Godot 3 module earlier)",
      not is_over_limit(3, 6, 7))

print("\n-- C. the fallback build must be honest --")
ok, dialog = decide(4, 6, *OFFICIAL)
check("official 4.5.2 build refuses a 4.6 pack", not ok)
check("and the dialog names the embedded engine", dialog and "4.5.2" in dialog, dialog or "")
ok, dialog = decide(4, 5, *OFFICIAL)
check("official 4.5.2 build still runs 4.5 packs", ok)

print("\n-- D. the label must come from the template, not from a default --")
# build.gradle.kts logic, ported
def build_config(prop_label=None, prop_max_minor=None, prop_unrestricted=None):
    label = prop_label if prop_label is not None else "4.7.2"   # default = shipping template
    max_minor = int(prop_max_minor) if prop_max_minor is not None else 7
    unrestricted = (prop_unrestricted if prop_unrestricted is not None else "true") == "true"
    return label, max_minor, unrestricted

check("no props at all -> custom template defaults (4.7.2 / 7 / true)",
      build_config() == ("4.7.2", 7, True), str(build_config()))
check("explicit fallback props -> 4.5.2 / 5 / false",
      build_config("4.5.2", "5", "false") == ("4.5.2", 5, False))
check("a local build no longer announces 4.5.2 by accident",
      build_config()[0] != "4.5.2")

print("\n-- E. the old behaviour would have failed A --")
old_label, old_max, old_unrestricted = "4.5.2", 5, False
ok_old, dlg_old = decide(4, 6, old_label, old_max, old_unrestricted)
check("old defaults reproduce the report exactly", (not ok_old) and "4.5.2" in (dlg_old or ""),
      dlg_old or "")

print("\nRESULT:", "ALL PASS" if all(results) else f"{results.count(False)} FAILED")
sys.exit(0 if all(results) else 1)
