#!/usr/bin/env python
# RPGForge Ren'Py 7 & 8 External Game Bootloader (Python 2.7 + Python 3.12 compatible)
# Zero monkey-patching of Ren'Py internals (100% pickle/rollback safe).
from __future__ import print_function, absolute_import

import hashlib
import os
import sys
import time
import traceback
import warnings


class _TeeStream(object):
    """Forwards stdout/stderr to both the original stream and rpgforge_renpy_session.log."""
    def __init__(self, orig, log_path):
        self._orig = orig
        self._log_path = log_path

    def write(self, data):
        if self._orig is not None:
            try:
                self._orig.write(data)
            except Exception:
                pass
        if data and self._log_path:
            try:
                with open(self._log_path, "a") as f:
                    if not isinstance(data, str):
                        data = str(data)
                    f.write(data)
                    f.flush()
            except Exception:
                pass

    def flush(self):
        if self._orig is not None:
            try:
                self._orig.flush()
            except Exception:
                pass

    def isatty(self):
        return False

    def __getattr__(self, name):
        return getattr(self._orig, name)


def _install_session_tee():
    pub = os.environ.get("ANDROID_PUBLIC", "")
    if not pub:
        return
    try:
        log_path = os.path.join(pub, "rpgforge_renpy_session.log")
        with open(log_path, "w") as f:
            f.write("[RPGForgeRenPy] Session log opened\n")
        if not isinstance(sys.stdout, _TeeStream):
            sys.stdout = _TeeStream(sys.stdout, log_path)
        if not isinstance(sys.stderr, _TeeStream):
            sys.stderr = _TeeStream(sys.stderr, log_path)
    except Exception:
        pass


def _boot_log(msg):
    line = "[RPGForgeRenPy] " + str(msg)
    try:
        print(line)
    except Exception:
        pass
    pub = os.environ.get("ANDROID_PUBLIC", "")
    if pub:
        try:
            with open(os.path.join(pub, "rpgforge_renpy_boot.log"), "a") as f:
                f.write(line + "\n")
                f.flush()
        except Exception:
            pass


def _resolve_game_paths():
    """
    Returns (ext_root, ext_gamedir) for the external Ren'Py game.
    Handles:
      - Standard PC game root containing game/
      - Direct selection of the game/ subfolder itself
      - Flat folder containing .rpy/.rpyc/.rpa directly
    """
    raw = os.environ.get("RPGFORGE_GAME_DIR", "").strip()
    if not raw:
        return None, None
    raw = os.path.abspath(raw)
    if os.path.isfile(raw):
        raw = os.path.dirname(raw)
    if not os.path.isdir(raw):
        return None, None

    sub_game = os.path.join(raw, "game")
    if os.path.isdir(sub_game):
        return raw, sub_game

    # User may have pointed directly at the "game" directory
    if os.path.basename(raw).lower() == "game":
        parent = os.path.dirname(raw)
        if parent and os.path.isdir(parent):
            return parent, raw

    return raw, raw


def _rpgforge_game_root():
    root, _ = _resolve_game_paths()
    return root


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


def _protect_sys_path(renpy_base, ext_root):
    """
    Keeps our module's renpy_base ALWAYS at sys.path[0] so a PC game's own desktop
    renpy/ or lib/ subfolder can NEVER shadow our Android librenpython.so Cython ABI.
    """
    norm_base = os.path.abspath(renpy_base)
    norm_ext = os.path.abspath(ext_root) if ext_root else None

    cleaned = []
    for p in sys.path:
        try:
            ap = os.path.abspath(p) if p else ""
        except Exception:
            ap = p
        if ap == norm_base:
            continue
        if norm_ext and ap == norm_ext:
            continue
        cleaned.append(p)

    sys.path[:] = [norm_base] + cleaned

    if ext_root:
        _, gamedir = _resolve_game_paths()
        if gamedir:
            py_pkgs = os.path.join(gamedir, "python-packages")
            if os.path.isdir(py_pkgs) and py_pkgs not in sys.path:
                sys.path.append(py_pkgs)


def _read_tail(path, max_chars=4000):
    try:
        if path and os.path.isfile(path):
            with open(path, "r") as f:
                data = f.read()
            if data.strip():
                return data[-max_chars:]
    except Exception:
        pass
    return ""


def _report_fatal_error(tb_text):
    _boot_log("FATAL ERROR:\n" + tb_text)

    ext_root = _rpgforge_game_root()
    pub = os.environ.get("ANDROID_PUBLIC", "")
    priv = os.environ.get("ANDROID_PRIVATE", "")

    # Append Ren'Py's own traceback.txt / log.txt if present for full diagnosis
    extra_sections = []
    for base in [ext_root, pub, priv]:
        if not base:
            continue
        for fname in ("traceback.txt", "log.txt"):
            content = _read_tail(os.path.join(base, fname), 3000)
            if content:
                extra_sections.append("=== " + fname + " ===\n" + content)
                break
        if extra_sections:
            break

    full_report = tb_text.strip()
    if extra_sections:
        full_report += "\n\n" + "\n\n".join(extra_sections)

    candidates = []
    if pub:
        candidates.append(os.path.join(pub, "rpgforge_renpy_error.txt"))
    if ext_root:
        candidates.append(os.path.join(ext_root, "rpgforge_renpy_error.txt"))
    candidates.append("/storage/emulated/0/Download/rpgforge_renpy_error.txt")

    for path in candidates:
        try:
            with open(path, "w") as f:
                f.write(full_report)
        except Exception:
            pass

    try:
        from jnius import autoclass
        act = autoclass("org.renpy.android.PythonSDLActivity").mActivity
        if act is not None:
            lines = [ln.strip() for ln in tb_text.strip().splitlines() if ln.strip()]
            summary = lines[-1] if lines else "Ren'Py startup failed"
            try:
                act.reportStartupError(summary[:200], full_report[:6000])
            except Exception:
                act.toastError("Ren'Py Error: " + summary[:180])
    except Exception:
        pass


def path_to_gamedir(basedir, name):
    renpy_base = path_to_renpy_base()
    ext_root, ext_gamedir = _resolve_game_paths()
    _protect_sys_path(renpy_base, ext_root)

    if ext_gamedir and os.path.isdir(ext_gamedir):
        _boot_log("path_to_gamedir -> " + ext_gamedir)
        return ext_gamedir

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


def path_to_saves(gamedir, save_directory=None):
    import renpy  # @UnresolvedImport

    ext_root = _rpgforge_game_root()
    isolated = os.environ.get("RPGFORGE_ISOLATED_SAVES", "1") == "1"

    if ext_root and isolated:
        game_saves = os.path.join(gamedir, "saves")
        if _test_writable(game_saves):
            _boot_log("Isolated saves -> " + game_saves)
            return game_saves

        tag = hashlib.md5(ext_root.encode("utf-8")).hexdigest()[:12]
        pub = os.environ.get("ANDROID_PUBLIC", os.environ.get("ANDROID_PRIVATE", gamedir))
        fallback = os.path.join(pub, "saves_" + tag)
        _test_writable(fallback)
        _boot_log("Fallback saves -> " + fallback)
        return fallback

    if renpy.android:
        paths = [
            os.path.join(os.environ.get("ANDROID_PUBLIC", ""), "saves"),
            os.path.join(os.environ.get("ANDROID_PRIVATE", ""), "saves"),
        ]
        for rv in paths:
            if rv and _test_writable(rv):
                return rv
        return paths[0]

    return os.path.join(gamedir, "saves")


def path_to_renpy_base():
    return os.path.abspath(os.path.dirname(os.path.abspath(__file__)))


def path_to_logdir(basedir):
    ext_root = _rpgforge_game_root()
    if ext_root and _test_writable(ext_root):
        return ext_root
    pub = os.environ.get("ANDROID_PUBLIC", "")
    if pub and _test_writable(pub):
        return pub
    return os.environ.get("ANDROID_PRIVATE", basedir)


def predefined_searchpath(commondir):
    import renpy  # @UnresolvedImport

    _protect_sys_path(path_to_renpy_base(), _rpgforge_game_root())

    # Apply mobile-safe RAM tuning so 4K PC visual novels don't OOM or stall black on Android
    try:
        if getattr(renpy.config, "image_cache_size_mb", 300) > 160:
            renpy.config.image_cache_size_mb = 128
    except Exception:
        pass

    if os.environ.get("RPGFORGE_DEV_CONSOLE", "1") == "1":
        try:
            renpy.config.console = True
        except Exception:
            pass

    # Expose config.glsl_version for Ren'Py 8.6+ scripts running on Ren'Py 8.5.3
    try:
        if not hasattr(renpy.config, "glsl_version"):
            renpy.config.glsl_version = 100
    except Exception:
        pass

    searchpath = [renpy.config.gamedir]
    if commondir and os.path.isdir(commondir):
        searchpath.append(commondir)
    _boot_log("searchpath -> " + " | ".join(searchpath))
    return searchpath


android = ("ANDROID_PRIVATE" in os.environ)


def main():
    _install_session_tee()
    start_ts = time.time()
    try:
        renpy_base = path_to_renpy_base()
        ext_root, ext_gamedir = _resolve_game_paths()
        _boot_log("Python " + sys.version.split()[0] + " starting; renpy_base=" + renpy_base)
        _boot_log("Resolved game root=" + str(ext_root) + " gamedir=" + str(ext_gamedir))

        if not ext_root or not ext_gamedir:
            raise RuntimeError(
                "External Ren'Py game folder not found: " + os.environ.get("RPGFORGE_GAME_DIR", "(empty)")
            )

        # Verify actual read access before handing off to Ren'Py
        try:
            entries = os.listdir(ext_gamedir)
            _boot_log("Game dir readable (" + str(len(entries)) + " entries)")
        except Exception as e:
            raise RuntimeError(
                "Cannot read Ren'Py game directory (grant All Files Access in Android Settings): "
                + ext_gamedir + " (" + str(e) + ")"
            )

        # Enforce Android-safe GLES2 renderer (desktop renderers like gl2/angle2/sw fail on Android)
        cur_renderer = os.environ.get("RENPY_RENDERER", "").strip().lower()
        if cur_renderer not in ("gles2",):
            os.environ["RENPY_RENDERER"] = "gles2"

        _protect_sys_path(renpy_base, ext_root)

        if len(sys.argv) <= 1 or not os.path.isdir(sys.argv[1]):
            sys.argv = [sys.argv[0], ext_root] + sys.argv[1:]

        warnings.simplefilter("ignore", DeprecationWarning)

        # Ensure built-in Cython/C _renpy module never exposes __file__ = None,
        # which crashes renpy/__init__.py (os.path.dirname(_renpy.__file__)) on Python 3.12 Android.
        try:
            import _renpy
            if not getattr(_renpy, "__file__", None):
                _renpy.__file__ = "built-in"
                _boot_log("Patched built-in _renpy.__file__ = 'built-in'")
        except Exception as _re:
            _boot_log("_renpy pre-check note: %s" % (_re,))

        _boot_log("Importing renpy.bootstrap...")
        import renpy.bootstrap

        renpy.__main__ = sys.modules[__name__]
        _boot_log("Entering renpy.bootstrap.bootstrap()...")
        renpy.bootstrap.bootstrap(renpy_base)
        _boot_log("renpy.bootstrap.bootstrap() returned normally.")

        # If Ren'Py caught a fatal game exception internally and wrote a fresh traceback.txt,
        # report it to RPGForge so the user immediately sees why the game closed.
        for tb_dir in (os.environ.get("ANDROID_PUBLIC", ""), ext_root):
            if not tb_dir:
                continue
            tb_file = os.path.join(tb_dir, "traceback.txt")
            try:
                if os.path.isfile(tb_file) and os.path.getmtime(tb_file) >= (start_ts - 2.0):
                    with open(tb_file, "r") as f:
                        tb_text = f.read()
                    if tb_text.strip():
                        _report_fatal_error(tb_text[-4000:])
                        break
            except Exception:
                pass
    except SystemExit as se:
        code = getattr(se, "code", 0)
        if code not in (None, 0):
            _report_fatal_error(
                "Ren'Py exited with status " + str(code) + " before normal shutdown.\n"
                "Check traceback.txt / log.txt below for script or engine version errors."
            )
        raise
    except Exception:
        _report_fatal_error(traceback.format_exc())
        raise


if __name__ == "__main__":
    main()
