#!/usr/bin/env python
# RPGForge Ren'Py 7 & 8 External Game Bootloader (Python 2.7 + Python 3.9 compatible)
from __future__ import print_function, absolute_import

import hashlib
import os
import sys
import warnings


def _rpgforge_game_root():
    d = os.environ.get("RPGFORGE_GAME_DIR", "").strip()
    if d and os.path.isdir(d):
        return os.path.abspath(d)
    return None


def path_to_gamedir(basedir, name):
    ext_root = _rpgforge_game_root()
    if ext_root:
        candidate = os.path.join(ext_root, "game")
        if os.path.isdir(candidate):
            return candidate
        return ext_root

    # Fallback: built-in welcome screen inside plugin private storage
    for i in (name, "game", "data"):
        if i == "renpy":
            continue
        gamedir = os.path.join(basedir, i)
        if os.path.isdir(gamedir):
            return gamedir
    return basedir


def path_to_common(renpy_base):
    path = os.path.join(renpy_base, "renpy", "common")
    if os.path.isdir(path):
        return path
    return None


def _test_writable(d):
    try:
        if not os.path.isdir(d):
            os.makedirs(d)
        fn = os.path.join(d, ".rpgforge_write_test")
        with open(fn, "w") as f:
            f.write("1")
        os.unlink(fn)
        return True
    except Exception:
        return False


def path_to_saves(gamedir, save_directory=None):
    import renpy  # @UnresolvedImport

    ext_root = _rpgforge_game_root()
    isolated = os.environ.get("RPGFORGE_ISOLATED_SAVES", "1") == "1"

    if ext_root and isolated:
        game_saves = os.path.join(gamedir, "saves")
        if _test_writable(game_saves):
            print("RPGForge isolated saves:", game_saves)
            return game_saves

        # Fallback: hash-keyed per-game save folder in ANDROID_PUBLIC
        tag = hashlib.md5(ext_root.encode("utf-8")).hexdigest()[:12]
        pub = os.environ.get("ANDROID_PUBLIC", os.environ.get("ANDROID_PRIVATE", gamedir))
        fallback = os.path.join(pub, "saves_" + tag)
        _test_writable(fallback)
        print("RPGForge fallback saves:", fallback)
        return fallback

    if renpy.android:
        paths = [
            os.path.join(os.environ.get("ANDROID_PUBLIC", ""), "saves"),
            os.path.join(os.environ.get("ANDROID_PRIVATE", ""), "saves"),
        ]
        for rv in paths:
            if rv and _test_writable(rv):
                print("Saving to", rv)
                return rv
        return paths[0]

    return os.path.join(gamedir, "saves")


def path_to_renpy_base():
    return os.path.abspath(os.path.dirname(os.path.abspath(__file__)))


def path_to_logdir(basedir):
    ext_root = _rpgforge_game_root()
    if ext_root and _test_writable(ext_root):
        return ext_root
    return os.environ.get("ANDROID_PUBLIC", basedir)


def predefined_searchpath(commondir):
    import renpy  # @UnresolvedImport

    searchpath = [renpy.config.gamedir]
    if commondir and os.path.isdir(commondir):
        searchpath.append(commondir)
    print("RPGForge Ren'Py searchpath:", " ".join(searchpath))
    return searchpath


android = ("ANDROID_PRIVATE" in os.environ)


def main():
    renpy_base = path_to_renpy_base()
    if renpy_base not in sys.path:
        sys.path.insert(0, renpy_base)

    # Also expose external game root's python-packages if present (for mods/custom libs)
    ext_root = _rpgforge_game_root()
    if ext_root:
        py_pkgs = os.path.join(ext_root, "game", "python-packages")
        if os.path.isdir(py_pkgs) and py_pkgs not in sys.path:
            sys.path.append(py_pkgs)
        try:
            os.chdir(ext_root)
        except Exception:
            pass

    warnings.simplefilter("ignore", DeprecationWarning)

    import renpy.bootstrap

    renpy.__main__ = sys.modules[__name__]

    # Honor developer console & auto-save preferences after config initialization
    dev_console = os.environ.get("RPGFORGE_DEV_CONSOLE", "1") == "1"
    if dev_console:
        os.environ["RENPY_DEVELOPER"] = "1"

    renpy.bootstrap.bootstrap(renpy_base)


if __name__ == "__main__":
    main()
