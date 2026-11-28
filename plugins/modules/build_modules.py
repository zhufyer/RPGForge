#!/usr/bin/env python3
"""
Builds the three downloadable RPGForge Engine Add-on Modules:
  - renpy8-rf01.1.tar.gz   (Ren'Py 8.5.3 / Python 3.12 runtime + RPGForge bootloader)
  - renpy7-rf0.1.1.tar.gz  (Ren'Py 7.7.1 / Python 2.7 runtime + RPGForge bootloader)
  - rpgmaker-rf01.5.tar.gz (RPG Maker MV/MZ/Classic NW.js & DKTools runtime shims & configs)

All three modules install directly inside RPGForge's internal storage (no external APKs needed!)
and are hosted on GitHub Releases for automatic on-demand download inside the app.
"""
import hashlib
import json
import os
import shutil
import tarfile
import zipfile
from pathlib import Path

CACHE_DIR = Path("/home/user/.cache/renpy-rapt")
STAGE_ROOT = Path("/home/user/.cache/build-env/work/rf-modules-stage")
OUT_DIR = Path("/home/user/rf-modules")
PLUGIN_SRC = Path("/home/user/RPGForge/plugins/renpy")
APP_ASSETS = Path("/home/user/RPGForge/app/src/main/assets")

STDLIB_SKIP_PARTS = {
    "idlelib", "tkinter", "turtledemo", "ensurepip", "lib-tk",
    "__pycache__", "plat-darwin", "plat-mac", "plat-sunos5",
}


def should_include_sdk_member(rel: str, py_lib_dir: str, all_rels: set) -> bool:
    if rel.endswith("/"):
        return False
    if rel.endswith((".so", ".dll", ".dylib", ".exe")):
        return False
    if rel.startswith("renpy/"):
        parts = set(rel.split("/"))
        if "__pycache__" in parts:
            return False
        if rel.endswith((".pyc", ".pyo")):
            if (rel[:-4] + ".py") in all_rels:
                return False
        return True
    if rel.startswith(py_lib_dir + "/"):
        parts = set(rel.split("/"))
        if parts & STDLIB_SKIP_PARTS:
            return False
        return True
    return False


def pack_dir_to_targz(src_dir: Path, out_tgz: Path):
    out_tgz.parent.mkdir(parents=True, exist_ok=True)
    added = set()
    with tarfile.open(out_tgz, "w:gz", format=tarfile.GNU_FORMAT) as tf:
        def add_path(full: Path, rel_str: str):
            chain = []
            cur_f, cur_r = full, rel_str
            while cur_r and cur_r != ".":
                chain.append((cur_f, cur_r))
                cur_f = cur_f.parent
                cur_r = os.path.dirname(cur_r)
            chain.reverse()
            for f, r in chain:
                if r not in added:
                    added.add(r)
                    tf.add(str(f), arcname=r, recursive=False)

        for root, dirs, files in os.walk(src_dir):
            dirs.sort()
            files.sort()
            root_p = Path(root)
            for d in dirs:
                fp = root_p / d
                add_path(fp, fp.relative_to(src_dir).as_posix())
            for fn in files:
                fp = root_p / fn
                add_path(fp, fp.relative_to(src_dir).as_posix())


def build_renpy_module(module_id: str, version: str, sdk_zip: Path, sdk_prefix: str, py_lib_dir: str, engine_desc: str) -> dict:
    stage = STAGE_ROOT / module_id
    if stage.exists():
        shutil.rmtree(stage)
    stage.mkdir(parents=True, exist_ok=True)

    count = 0
    with zipfile.ZipFile(sdk_zip, "r") as zf:
        all_rels = {
            info.filename[len(sdk_prefix):]
            for info in zf.infolist()
            if info.filename.startswith(sdk_prefix)
        }
        for info in zf.infolist():
            name = info.filename
            if not name.startswith(sdk_prefix):
                continue
            rel = name[len(sdk_prefix):]
            if not should_include_sdk_member(rel, py_lib_dir, all_rels):
                continue
            dest = stage / rel
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as src, open(dest, "wb") as dst:
                shutil.copyfileobj(src, dst)
            count += 1

    shutil.copy2(PLUGIN_SRC / "rpgforge_main.py", stage / "main.py")
    (stage / "game").mkdir(parents=True, exist_ok=True)
    shutil.copy2(PLUGIN_SRC / "stub_script.rpy", stage / "game" / "script.rpy")
    (stage / "rf_module.json").write_text(json.dumps({
        "id": module_id,
        "version": version,
        "engine": engine_desc,
        "files": count,
    }, indent=2), encoding="utf-8")

    out_tgz = OUT_DIR / f"{version}.tar.gz"
    pack_dir_to_targz(stage, out_tgz)
    sha256 = hashlib.sha256(out_tgz.read_bytes()).hexdigest()
    size = out_tgz.stat().st_size
    print(f"[{version}] Packed {count} files -> {out_tgz.name} ({size / 1e6:.2f} MB, sha256={sha256[:12]}...)")
    return {"id": module_id, "version": version, "file": out_tgz.name, "size": size, "sha256": sha256}


def build_rpgmaker_module() -> dict:
    module_id = "rpgmaker"
    version = "rpgmaker-rf01.5"
    stage = STAGE_ROOT / module_id
    if stage.exists():
        shutil.rmtree(stage)
    stage.mkdir(parents=True, exist_ok=True)

    # Copy MV/MZ runtime shim & compatibility pack
    runtime_dst = stage / "runtime"
    runtime_dst.mkdir(parents=True, exist_ok=True)
    shim_src = APP_ASSETS / "runtime" / "rpgforge_shim.js"
    if shim_src.exists():
        shutil.copy2(shim_src, runtime_dst / "rpgforge_shim.js")

    # Engine compatibility profiles for MV, MZ, RGSS & EasyRPG
    (stage / "profiles.json").write_text(json.dumps({
        "module": version,
        "engines": ["RPG_MAKER_MZ", "RPG_MAKER_MV", "RPG_MAKER_VX_ACE", "RPG_MAKER_VX", "RPG_MAKER_XP", "RPG_MAKER_2003", "RPG_MAKER_2000"],
        "features": [
            "NW.js & Node.js fs/path.posix compatibility (DKTools & DKTools_Localization)",
            "Lazy zero-walk CaseInsensitiveVfs with .m4a <-> .ogg audio fallback",
            "Rate-limited SceneManager exception guard & missing asset fallback",
            "PIXI WebGL texture clamp & Canvas 2D fallback",
            "Live Cheat Engine & customizable virtual gamepad",
            "RGSS & EasyRPG RTP resolver"
        ]
    }, indent=2), encoding="utf-8")
    (stage / "rf_module.json").write_text(json.dumps({
        "id": module_id,
        "version": version,
        "engine": "RPG Maker MV / MZ / XP / VX / VX Ace / 2000 / 2003",
    }, indent=2), encoding="utf-8")

    out_tgz = OUT_DIR / f"{version}.tar.gz"
    pack_dir_to_targz(stage, out_tgz)
    sha256 = hashlib.sha256(out_tgz.read_bytes()).hexdigest()
    size = out_tgz.stat().st_size
    print(f"[{version}] Packed RPG Maker module -> {out_tgz.name} ({size / 1e3:.1f} KB, sha256={sha256[:12]}...)")
    return {"id": module_id, "version": version, "file": out_tgz.name, "size": size, "sha256": sha256}


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    manifest = [
        build_renpy_module(
            module_id="renpy8",
            version="renpy8-rf01.1",
            sdk_zip=CACHE_DIR / "sdk853.zip",
            sdk_prefix="renpy-8.5.3-sdk/",
            py_lib_dir="lib/python3.12",
            engine_desc="Ren'Py 8.5.3 (Python 3.12 + SDL2)",
        ),
        build_renpy_module(
            module_id="renpy7",
            version="renpy7-rf0.1.1",
            sdk_zip=CACHE_DIR / "sdk7.zip",
            sdk_prefix="renpy-7.7.1-sdk/",
            py_lib_dir="lib/python2.7",
            engine_desc="Ren'Py 7.7.1 (Python 2.7 + SDL2)",
        ),
        build_rpgmaker_module(),
    ]
    (OUT_DIR / "modules_manifest.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print("All 3 modules built cleanly in", OUT_DIR)


if __name__ == "__main__":
    main()
