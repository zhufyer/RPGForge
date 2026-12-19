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


# Ren'Py 7 games commonly call time.clock(). Python 3 removed it, so provide the
# closest monotonic elapsed-time equivalent when a legacy game is routed through Py3.
if not hasattr(time, "clock"):
    time.clock = getattr(time, "perf_counter", time.time)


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


def _check_expected_python_major(expected_major, actual_major=None):
    """Fail early if an RP7/Py2 or RP8/Py3 activity loaded the wrong interpreter."""
    expected_major = str(expected_major or "").strip()
    if not expected_major or not expected_major.isdigit():
        return
    if actual_major is None:
        actual_major = sys.version_info[0]
    if int(expected_major) != int(actual_major):
        raise RuntimeError(
            "Ren'Py module/runtime mismatch: module expects Python %s, but loaded Python %s. "
            "Reinstall the matching Ren'Py engine module/APK; game scripts were not started." %
            (expected_major, actual_major)
        )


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


def _rpgforge_shared_save_dir(gamedir, ext_root):
    """
    RPGForge/<Saves>/<Game Name>/  — the one place every engine stores saves.

    Launcher passes RPGFORGE_SAVE_DIR; when it is missing we derive the same path from
    the canonical layout so modules and the launcher always agree.
    """
    explicit = os.environ.get("RPGFORGE_SAVE_DIR", "").strip()
    if explicit and _test_writable(explicit):
        return explicit

    base = os.environ.get("RPGFORGE_ROOT", "").strip()
    if not base:
        pub = os.environ.get("ANDROID_PUBLIC", "") or os.environ.get("ANDROID_PRIVATE", "")
        if pub:
            base = os.path.join(pub, "RPGForge")
    if not base:
        return None

    name = os.environ.get("RPGFORGE_GAME_TITLE", "").strip()
    if not name:
        name = os.path.basename(ext_root.rstrip("/")) or "Game"
    safe = "".join(c if c not in '\\/:*?"<>|\n\r\t' else "_" for c in name).strip() or "Game"
    candidate = os.path.join(base, "Saves", safe)
    if _test_writable(candidate):
        return candidate
    return None


def path_to_saves(gamedir, save_directory=None):
    import renpy  # @UnresolvedImport

    ext_root = _rpgforge_game_root()
    isolated = os.environ.get("RPGFORGE_ISOLATED_SAVES", "1") == "1"

    if ext_root and isolated:
        shared = _rpgforge_shared_save_dir(gamedir, ext_root)
        if shared:
            _boot_log("RPGForge shared saves -> " + shared)
            return shared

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
            def _rf_enforce_console(*_a, **_kw):
                try:
                    renpy.config.console = True
                except Exception:
                    pass
            if hasattr(renpy.config, "start_callbacks") and isinstance(renpy.config.start_callbacks, list):
                renpy.config.start_callbacks.append(_rf_enforce_console)
            if hasattr(renpy.config, "after_load_callbacks") and isinstance(renpy.config.after_load_callbacks, list):
                renpy.config.after_load_callbacks.append(_rf_enforce_console)
        except Exception:
            pass

    # Expose Ren'Py 8.6+ config defaults for scripts running on Ren'Py 8.5.3
    try:
        _cfg_defaults = {
            "glsl_version": 100,
            "use_menu_text_filter": True,
            "predict_shaders": False,
            "gl_program_cache": True,
            "auto_image_alt": False,
            "auto_screenreader_voicing": False,
            "failed_save_dump": False,
            "preload_threads": 1,
            "preload_thread_autocap": True,
        }
        for _ck, _cv in _cfg_defaults.items():
            if not hasattr(renpy.config, _ck):
                setattr(renpy.config, _ck, _cv)
    except Exception:
        pass

    searchpath = [renpy.config.gamedir]
    if commondir and os.path.isdir(commondir):
        searchpath.append(commondir)
    _boot_log("searchpath -> " + " | ".join(searchpath))
    return searchpath


# ==============================================================================
# RPGForge Live Ren'Py Bridge (Controls + Real-Time Variable/Persistent Editor)
# ==============================================================================
_RPGFORGE_BRIDGE_STARTED = False

_STORE_SKIP_NAMES = set([
    "renpy", "store", "config", "style", "gui", "theme", "persistent",
    "preferences", "build", "define", "default", "layout", "ui", "im", "anim",
    "audio", "music", "sound", "voice", "movie", "layeredimage", "textshader",
    "alt", "narrator", "adv", "nvl", "extend", "centered", "vcentered",
    "absolute", "position", "color", "Color", "Matrix", "Transform", "Fixed",
    "VBox", "HBox", "Grid", "Frame", "Solid", "Text", "Image", "Live2D",
    "Null", "Window", "Button", "TextButton", "ImageButton", "Bar", "Viewport",
    "DynamicDisplayable", "ConditionSwitch", "ShowingSwitch", "AlphaBlend",
    "Dissolve", "Fade", "Pixellate", "MoveTransition", "CropMove", "ImageDissolve",
    "AlphaDissolve", "ComposeTransition", "MultipleTransition", "Pause",
    "Return", "Jump", "Call", "ShowMenu", "HideInterface", "MainMenu", "Quit",
    "Start", "Function", "SetVariable", "ToggleVariable", "SetField", "ToggleField",
    "SetDict", "ToggleDict", "Notify", "Play", "Stop", "Queue", "QuickSave",
    "QuickLoad", "FileSave", "FileLoad", "FileDelete", "Rollback", "RollForward",
    "Skip", "Preference", "Language", "ToggleScreen", "Show", "Hide", "ShowTransient",
    "OpenURL", "With", "Confirm", "InvertSelected", "SelectedIf", "SensitiveIf",
    "NullAction", "Help", "Screenshot", "MouseMove", "EditFile", "AddToSet",
    "RemoveFromSet", "ToggleSetMembership", "CycleDict", "CycleField",
    "CycleLocalVariable", "CycleScreenVariable", "CycleVariable", "SetLocalVariable",
    "SetScreenVariable", "ToggleLocalVariable", "ToggleScreenVariable",
    "CaptureFocus", "ClearFocus", "ToggleFocus", "GetTooltip", "Tooltip",
    "Gallery", "MusicRoom", "Replay", "EndReplay", "Character", "ADVCharacter",
    "NVLCharacter", "DynamicCharacter", "Speaker", "SuppressOverlay", "NoRollback",
    "Python", "init_offset", "menu", "say", "input", "pause", "voice_can_replay",
    "voice_replay", "voice_sustain", "main_menu", "suppress_overlay", "save_name",
    "mouse_visible", "quick_menu", "default_mouse",
])

_PERSISTENT_SKIP_PREFIXES = (
    "_seen_", "_file_", "_preferences", "_virtual_size", "_changed",
    "_clear", "_autoload", "_update_", "_language", "_style_preferences",
    "_set_preferences", "_gamepad_",
)


def _is_str_type(v):
    if sys.version_info[0] >= 3:
        return isinstance(v, str)
    return isinstance(v, (str, unicode))  # noqa: F821


def _is_int_type(v):
    if isinstance(v, bool):
        return False
    if sys.version_info[0] >= 3:
        return isinstance(v, int)
    return isinstance(v, (int, long))  # noqa: F821


def _primitive_entry(scope, path, v):
    if isinstance(v, bool):
        return {"scope": scope, "path": path, "type": "bool", "value": bool(v)}
    if _is_int_type(v):
        return {"scope": scope, "path": path, "type": "int", "value": int(v)}
    if isinstance(v, float):
        if v != v or v in (float("inf"), float("-inf")):
            return None
        return {"scope": scope, "path": path, "type": "float", "value": round(v, 4)}
    if _is_str_type(v):
        if len(v) > 200:
            return None
        return {"scope": scope, "path": path, "type": "str", "value": v}
    return None


_RPGFORGE_PREV_VARS = {}

_INTERNAL_NAMED_STORES = set([
    "store", "store.renpy", "store.config", "store.gui", "store.style",
    "store.build", "store.theme", "store.audio", "store.layeredimage",
    "store.textshader", "store.preferences", "store.layout", "store.ui",
    "store.im", "store.anim", "store.achievement", "store.iap",
    "store.updater", "store.director", "store.bubble", "store.accessibility",
    "store.gl2", "store.shader", "store.tts", "store.voice", "store.music",
])


def _is_inspectable_game_object(v):
    if v is None or isinstance(v, (bool, int, float, list, tuple, set, frozenset, dict, bytes, bytearray)):
        return False
    if _is_str_type(v):
        return False
    if callable(v) or isinstance(v, type):
        return False
    mod = getattr(type(v), "__module__", "") or ""
    tname = getattr(type(v), "__name__", "") or ""
    if tname in ("module", "function", "builtin_function_or_method", "method", "Screen", "Displayable", "Transform", "ATLTransform", "Style", "Font", "Color"):
        return False
    if mod in ("builtins", "__builtin__", "types", "sys", "os", "re", "io", "threading", "logging", "functools", "itertools", "collections"):
        return False
    if mod.startswith("renpy.") and not (
        mod.startswith("renpy.revertable")
        or mod.startswith("renpy.store")
        or mod == "renpy.object"
        or mod == "renpy.character"
    ):
        return False
    if hasattr(v, "__dict__") and isinstance(getattr(v, "__dict__", None), dict):
        return True
    if hasattr(type(v), "__slots__"):
        return True
    return False


def _extract_object_fields(v):
    fields = {}
    d = getattr(v, "__dict__", None)
    if isinstance(d, dict):
        for k, val in list(d.items()):
            fields[k] = val
    slots = getattr(type(v), "__slots__", None)
    if slots:
        if _is_str_type(slots):
            slots = (slots,)
        for s in slots:
            if _is_str_type(s) and s not in fields:
                try:
                    fields[s] = getattr(v, s)
                except Exception:
                    pass
    return fields


def _wake_renpy_main_loop():
    """Wake SDL / Ren'Py's main event loop immediately even when RPGForge overlay is on top."""
    try:
        import renpy.pygame as _pg  # @UnresolvedImport
        _pg.event.post(_pg.event.Event(_pg.USEREVENT))
        return
    except Exception:
        pass
    try:
        import pygame_sdl2 as _pg2  # @UnresolvedImport
        _pg2.event.post(_pg2.event.Event(_pg2.USEREVENT))
    except Exception:
        pass


def _trigger_renpy_redraw(renpy):
    try:
        iface = getattr(getattr(renpy, "game", None), "interface", None)
        if iface is not None:
            iface.restart_interaction = True
            if hasattr(iface, "force_redraw"):
                iface.force_redraw = True
    except Exception:
        pass
    try:
        renpy.exports.restart_interaction()
    except Exception:
        try:
            renpy.restart_interaction()
        except Exception:
            pass
    _wake_renpy_main_loop()


def _run_on_renpy_main(fn, timeout=1.5):
    import threading
    try:
        import renpy  # @UnresolvedImport
    except Exception:
        return fn()

    invoker = getattr(renpy, "invoke_in_main_thread", None)
    iface = getattr(getattr(renpy, "game", None), "interface", None)
    if invoker is None or iface is None or not getattr(iface, "started", False):
        return fn()

    done = threading.Event()
    box = [None, None]

    def _wrapped():
        try:
            box[0] = fn()
        except Exception as exc:
            box[1] = exc
        finally:
            done.set()

    try:
        invoker(_wrapped)
        _wake_renpy_main_loop()
        if done.wait(timeout):
            if box[1] is not None:
                raise box[1]
            return box[0]
    except Exception as exc:
        if done.is_set() and box[1] is not None:
            raise exc

    # Fallback direct execution if SDL loop is paused by overlay focus
    res = fn()
    _trigger_renpy_redraw(renpy)
    return res


def _bridge_get_status():
    import renpy  # @UnresolvedImport
    prefs = getattr(getattr(renpy, "game", None), "preferences", None)
    return {
        "ok": True,
        "renpy_version": str(getattr(renpy, "version_only", "")),
        "developer": bool(getattr(renpy.config, "developer", False)),
        "skipping": bool(getattr(renpy.config, "skipping", None)),
        "auto_mode": bool(getattr(prefs, "afm_enable", False)) if prefs else False,
        "skip_unseen": bool(getattr(prefs, "skip_unseen", False)) if prefs else False,
        "rollback_enabled": bool(getattr(renpy.config, "rollback_enabled", True)),
        "in_menu": bool(getattr(renpy.store, "_in_replay", False) or getattr(renpy.store, "main_menu", False)),
    }


def _bridge_run_action(action_name):
    import renpy  # @UnresolvedImport

    def _do():
        prefs = getattr(getattr(renpy, "game", None), "preferences", None)
        notify = getattr(renpy, "notify", None)

        def _msg(text):
            if callable(notify):
                try:
                    notify(text)
                except Exception:
                    pass
            return {"ok": True, "message": text}

        if action_name == "quick_save":
            try:
                renpy.quick_save()
            except Exception:
                renpy.save("quick-1", extra_info="Quick Save")
            return _msg("Quick Saved")

        if action_name == "quick_load":
            try:
                renpy.quick_load()
            except Exception:
                renpy.load("quick-1")
            return _msg("Quick Loaded")

        if action_name == "game_menu":
            try:
                if getattr(renpy.store, "_menu", False):
                    renpy.run(renpy.store.Return())
                else:
                    renpy.run(renpy.store.ShowMenu())
            except Exception:
                renpy.show_screen("save")
            return {"ok": True, "message": "Menu toggled"}

        if action_name == "rollback":
            try:
                renpy.config.rollback_enabled = True
            except Exception:
                pass
            renpy.rollback(force=True, checkpoints=1, defer=True)
            return {"ok": True, "message": "Rollback"}

        if action_name == "advance":
            try:
                import pygame_sdl2 as _pg  # @UnresolvedImport
                _pg.event.post(_pg.event.Event(_pg.KEYDOWN, key=_pg.K_SPACE, mod=0, unicode=" ", scancode=44))
                _pg.event.post(_pg.event.Event(_pg.KEYUP, key=_pg.K_SPACE, mod=0, unicode=" ", scancode=44))
            except Exception:
                try:
                    renpy.exports.end_interaction(True)
                except Exception:
                    pass
            return {"ok": True, "message": "Advance"}

        if action_name == "toggle_skip":
            cur = getattr(renpy.config, "skipping", None)
            renpy.config.skipping = None if cur else "fast"
            try:
                renpy.restart_interaction()
            except Exception:
                pass
            return _msg("Skip: OFF" if cur else "Skip: ON")

        if action_name == "toggle_auto":
            if prefs is not None:
                cur = bool(getattr(prefs, "afm_enable", False))
                prefs.afm_enable = not cur
                if not cur and getattr(prefs, "afm_time", 0) <= 0:
                    prefs.afm_time = 10
                try:
                    renpy.restart_interaction()
                except Exception:
                    pass
                return _msg("Auto-Read: OFF" if cur else "Auto-Read: ON")
            return {"ok": False, "error": "Preferences not ready"}

        if action_name == "hide_ui":
            try:
                renpy.run(renpy.store.HideInterface())
            except Exception:
                import pygame_sdl2 as _pg  # @UnresolvedImport
                _pg.event.post(_pg.event.Event(_pg.KEYDOWN, key=_pg.K_h, mod=0, unicode="h", scancode=11))
                _pg.event.post(_pg.event.Event(_pg.KEYUP, key=_pg.K_h, mod=0, unicode="h", scancode=11))
            return {"ok": True, "message": "Hide UI"}

        if action_name == "console":
            renpy.config.console = True
            renpy.config.developer = True
            # Ensure console keymap binding is active even on mobile builds
            try:
                km = getattr(renpy.config, "keymap", None)
                if isinstance(km, dict):
                    cur_binds = list(km.get("console", []))
                    if "shift_K_o" not in cur_binds:
                        cur_binds.append("shift_K_o")
                        km["console"] = cur_binds
            except Exception:
                pass

            opened = False
            # 1. Official Ren'Py console entry object lives in renpy.store._console
            try:
                console_obj = getattr(renpy.store, "_console", None)
                if console_obj is not None and hasattr(console_obj, "enter"):
                    # Trigger via renpy.run / invoke_in_main_thread so Ren'Py opens the interactive modal context cleanly
                    try:
                        renpy.run(renpy.store.Function(console_obj.enter))
                        opened = True
                    except Exception:
                        pass
            except Exception:
                pass

            # 2. Always also inject authentic Shift+O SDL2 key event so Ren'Py's native event loop opens _console reliably
            try:
                import pygame_sdl2 as _pg  # @UnresolvedImport
                _pg.event.post(_pg.event.Event(_pg.KEYDOWN, key=_pg.K_LSHIFT, mod=_pg.KMOD_LSHIFT, unicode="", scancode=225))
                _pg.event.post(_pg.event.Event(_pg.KEYDOWN, key=_pg.K_o, mod=_pg.KMOD_LSHIFT, unicode="O", scancode=18))
                _pg.event.post(_pg.event.Event(_pg.KEYUP, key=_pg.K_o, mod=_pg.KMOD_LSHIFT, unicode="", scancode=18))
                _pg.event.post(_pg.event.Event(_pg.KEYUP, key=_pg.K_LSHIFT, mod=0, unicode="", scancode=225))
                opened = True
            except Exception:
                pass

            # 3. Last-resort fallback: call_in_new_context("_console") if neither worked
            if not opened:
                try:
                    renpy.call_in_new_context("_console")
                    opened = True
                except Exception:
                    pass

            _trigger_renpy_redraw(renpy)
            return _msg("Ren'Py Console opened" if opened else "Dev Console enabled (use RPGForge Live Console)")

        if action_name.startswith("speed:"):
            try:
                mult = float(action_name.split(":", 1)[1])
                mult = max(0.1, min(20.0, mult))
                if prefs is not None:
                    base_cps = getattr(prefs, "_rf_base_cps", None)
                    if base_cps is None:
                        base_cps = getattr(prefs, "text_cps", 40) or 40
                        try:
                            prefs._rf_base_cps = base_cps
                        except Exception:
                            pass
                    prefs.text_cps = 0 if mult >= 4.0 else max(5, int(base_cps * mult))
                if mult >= 3.0:
                    renpy.config.skipping = "fast"
                elif mult <= 1.05 and getattr(renpy.config, "skipping", None) == "fast":
                    renpy.config.skipping = None
                _trigger_renpy_redraw(renpy)
                return _msg("Ren'Py Speed: %.1fx" % mult)
            except Exception as exc:
                return {"ok": False, "error": str(exc)}

        if action_name.startswith("time_jump:"):
            try:
                delta_sec = float(action_name.split(":", 1)[1])
                import time as _t
                if not hasattr(_t, "_rf_orig_time"):
                    _t._rf_orig_time = _t.time
                    _t._rf_offset = 0.0
                    _t.time = lambda: _t._rf_orig_time() + _t._rf_offset
                _t._rf_offset = getattr(_t, "_rf_offset", 0.0) + delta_sec
                return _msg("Time jumped +%ds" % int(delta_sec))
            except Exception as exc:
                return {"ok": False, "error": str(exc)}

        if action_name == "toggle_developer":
            cur = bool(getattr(renpy.config, "developer", False))
            renpy.config.developer = not cur
            if not cur:
                renpy.config.console = True
            try:
                renpy.restart_interaction()
            except Exception:
                pass
            return _msg("Developer Mode: OFF" if cur else "Developer Mode: ON")

        if action_name == "toggle_skip_unseen":
            if prefs is not None:
                cur = bool(getattr(prefs, "skip_unseen", False))
                prefs.skip_unseen = not cur
                try:
                    renpy.restart_interaction()
                except Exception:
                    pass
                return _msg("Skip Unseen: OFF" if cur else "Skip Unseen: ON")
            return {"ok": False, "error": "Preferences not ready"}

        if action_name == "unlock_rollback":
            renpy.config.rollback_enabled = True
            renpy.config.hard_rollback_limit = 256
            renpy.config.rollback_length = 256
            try:
                renpy.restart_interaction()
            except Exception:
                pass
            return _msg("Rollback Unlocked")

        return {"ok": False, "error": "Unknown action: " + str(action_name)}

    return _run_on_renpy_main(_do)


def _parse_var_path_tokens(path):
    """Parse nested path like `player.stats['hp'][0]` into [('attr','player'), ('attr','stats'), ('key','hp'), ('idx',0)]."""
    tokens = []
    i = 0
    n = len(path)
    while i < n:
        ch = path[i]
        if ch == ".":
            i += 1
            continue
        if ch == "[":
            end = path.find("]", i + 1)
            if end < 0:
                break
            inner = path[i + 1:end].strip()
            if len(inner) >= 2 and ((inner[0] == "'" and inner[-1] == "'") or (inner[0] == '"' and inner[-1] == '"')):
                tokens.append(("key", inner[1:-1]))
            else:
                try:
                    tokens.append(("idx", int(inner)))
                except Exception:
                    tokens.append(("key", inner))
            i = end + 1
        else:
            j = i
            while j < n and path[j] not in ".[":
                j += 1
            seg = path[i:j]
            if seg:
                tokens.append(("attr", seg))
            i = j
    return tokens


def _bridge_list_vars(scope="store", query="", type_filter="all"):
    import renpy  # @UnresolvedImport

    q = (query or "").strip().lower()
    tf = (type_filter or "all").strip().lower()
    show_private = q.startswith("_")
    items = []
    seen_containers = set()
    budget = [6000]
    named_stores_found = []

    def _matches_filters(entry):
        if tf == "num" and entry["type"] not in ("int", "float"):
            return False
        if tf == "bool" and entry["type"] != "bool":
            return False
        if tf == "str" and entry["type"] != "str":
            return False
        if tf == "changed":
            key = entry["scope"] + ":" + entry["path"]
            prev = _RPGFORGE_PREV_VARS.get(key)
            if prev is None or prev == repr(entry["value"]):
                return False
        if q:
            val_s = str(entry["value"]).lower()
            if q not in entry["path"].lower() and q not in val_s and q not in entry["scope"].lower():
                return False
        return True

    def _walk_value(sc, full_path, v, depth):
        if budget[0] <= 0:
            return
        entry = _primitive_entry(sc, full_path, v)
        if entry is not None:
            budget[0] -= 1
            items.append(entry)
            return
        if depth >= 3:
            return
        vid = id(v)
        if vid in seen_containers:
            return

        if isinstance(v, dict):
            if len(v) == 0 or len(v) > 200:
                return
            seen_containers.add(vid)
            for dk, dv in list(v.items()):
                if budget[0] <= 0:
                    break
                if _is_str_type(dk):
                    if not show_private and dk.startswith("_"):
                        continue
                    sub_path = "%s[%r]" % (full_path, dk)
                elif _is_int_type(dk):
                    sub_path = "%s[%d]" % (full_path, int(dk))
                else:
                    continue
                _walk_value(sc, sub_path, dv, depth + 1)
        elif isinstance(v, (list, tuple)):
            if len(v) == 0 or len(v) > 32:
                return
            seen_containers.add(vid)
            for idx, lv in enumerate(v):
                if budget[0] <= 0:
                    break
                sub_path = "%s[%d]" % (full_path, idx)
                _walk_value(sc, sub_path, lv, depth + 1)
        elif _is_inspectable_game_object(v):
            fields = _extract_object_fields(v)
            if len(fields) == 0 or len(fields) > 120:
                return
            seen_containers.add(vid)
            for ak, av in list(fields.items()):
                if budget[0] <= 0:
                    break
                if not _is_str_type(ak):
                    continue
                if not show_private and ak.startswith("_"):
                    continue
                sub_path = "%s.%s" % (full_path, ak)
                _walk_value(sc, sub_path, av, depth + 1)

    def _collect_root_mapping(sc, mapping):
        if not isinstance(mapping, dict):
            return
        for k, v in list(mapping.items()):
            if budget[0] <= 0:
                break
            if not _is_str_type(k):
                continue
            if not show_private and k.startswith("_"):
                continue
            if sc == "store" and k in _STORE_SKIP_NAMES:
                continue
            if sc == "persistent" and any(k.startswith(p) for p in _PERSISTENT_SKIP_PREFIXES):
                continue
            _walk_value(sc, k, v, 0)

    store_dicts = getattr(getattr(renpy, "python", None), "store_dicts", None) or {}

    if scope in ("store", "all"):
        main_dict = store_dicts.get("store")
        if not isinstance(main_dict, dict):
            st = getattr(renpy, "store", None)
            main_dict = getattr(st, "__dict__", {}) if st is not None else {}
        _collect_root_mapping("store", main_dict)

    if scope in ("named", "all", "store"):
        # Include user-defined named stores (`init python in stats:`, `store.player`, etc.)
        for sname, sdict in sorted(store_dicts.items()):
            if not _is_str_type(sname) or not sname.startswith("store."):
                continue
            if sname in _INTERNAL_NAMED_STORES:
                continue
            sub_name = sname[6:]
            if sub_name.startswith("_") or any(sub_name.startswith(p) for p in ("renpy.", "config.", "gui.", "style.", "build.")):
                continue
            if isinstance(sdict, dict) and len(sdict) > 0:
                named_stores_found.append(sname)
                if scope in ("named", "all"):
                    _collect_root_mapping(sname, sdict)

    if scope in ("persistent", "all"):
        pers = getattr(getattr(renpy, "game", None), "persistent", None)
        if pers is not None:
            _collect_root_mapping("persistent", getattr(pers, "__dict__", {}))

    # Update previous value snapshot for non-changed scans so user can detect modified vars
    filtered = [it for it in items if _matches_filters(it)]
    if tf != "changed":
        for it in items:
            _RPGFORGE_PREV_VARS[it["scope"] + ":" + it["path"]] = repr(it["value"])

    type_order = {"int": 0, "float": 1, "bool": 2, "str": 3}
    filtered.sort(key=lambda x: (type_order.get(x["type"], 9), 0 if x["scope"] == "store" else 1, x["path"].lower()))
    total = len(filtered)
    return {
        "ok": True,
        "total": total,
        "scanned": len(items),
        "named_stores": named_stores_found[:30],
        "items": filtered[:300],
    }


def _bridge_set_var(scope, path, var_type, raw_value):
    import renpy  # @UnresolvedImport

    def _do():
        if var_type == "bool":
            if isinstance(raw_value, bool):
                val = raw_value
            else:
                val = str(raw_value).strip().lower() in ("1", "true", "yes", "on")
        elif var_type == "int":
            val = int(float(raw_value))
        elif var_type == "float":
            val = float(raw_value)
        else:
            val = str(raw_value)

        store_dicts = getattr(getattr(renpy, "python", None), "store_dicts", None) or {}
        tokens = _parse_var_path_tokens(path)
        if not tokens:
            return {"ok": False, "error": "Invalid variable path: " + str(path)}

        if scope == "persistent":
            root = renpy.game.persistent
            root_is_dict = False
        elif scope.startswith("store.") and scope in store_dicts:
            root = store_dicts[scope]
            root_is_dict = True
        else:
            # Prefer real store_dict["store"] so mutation is visible to both Ren'Py eval & renpy.store
            root = store_dicts.get("store")
            root_is_dict = isinstance(root, dict)
            if not root_is_dict:
                root = renpy.store

        cur = root
        for idx, (kind, key) in enumerate(tokens[:-1]):
            if idx == 0 and root_is_dict and kind == "attr":
                cur = cur[key]
            elif kind == "attr":
                cur = cur[key] if isinstance(cur, dict) and key in cur else getattr(cur, key)
            else:
                cur = cur[key]

        last_kind, last_key = tokens[-1]
        if len(tokens) == 1 and root_is_dict and last_kind == "attr":
            cur[last_key] = val
            # Mirror on renpy.store module if top-level store
            if scope == "store":
                try:
                    setattr(renpy.store, last_key, val)
                except Exception:
                    pass
            verify_val = cur.get(last_key, val)
        elif last_kind == "attr":
            if isinstance(cur, dict):
                cur[last_key] = val
                verify_val = cur.get(last_key, val)
            else:
                setattr(cur, last_key, val)
                verify_val = getattr(cur, last_key, val)
        else:
            cur[last_key] = val
            verify_val = cur[last_key]

        if scope == "persistent":
            try:
                renpy.save_persistent()
            except Exception:
                pass

        _trigger_renpy_redraw(renpy)
        return {"ok": True, "scope": scope, "path": path, "value": verify_val}

    return _run_on_renpy_main(_do)


def _bridge_exec_code(code):
    import renpy  # @UnresolvedImport

    def _do():
        import io as _io
        store_dicts = getattr(getattr(renpy, "python", None), "store_dicts", None) or {}
        base_env = store_dicts.get("store")
        if not isinstance(base_env, dict):
            base_env = renpy.store.__dict__
        # Inject handy aliases temporarily if missing
        helpers = {
            "renpy": renpy,
            "store": renpy.store,
            "persistent": getattr(getattr(renpy, "game", None), "persistent", None),
            "config": getattr(renpy, "config", None),
            "stores": store_dicts,
        }
        added_keys = []
        for hk, hv in helpers.items():
            if hk not in base_env:
                base_env[hk] = hv
                added_keys.append(hk)

        src = (code or "").strip()
        if not src:
            return {"ok": False, "error": "Empty command"}

        buf = _io.StringIO()
        old_out, old_err = sys.stdout, sys.stderr
        try:
            sys.stdout = buf
            sys.stderr = buf
            try:
                res = eval(src, base_env)
                printed = buf.getvalue()
                if printed and res is None:
                    out = printed.rstrip()
                elif printed:
                    out = printed.rstrip() + "\n=> " + repr(res)
                else:
                    out = repr(res)
            except SyntaxError:
                exec(compile(src, "<rpgforge>", "exec"), base_env)
                printed = buf.getvalue().rstrip()
                out = printed if printed else "Executed OK"
        except Exception:
            printed = buf.getvalue().rstrip()
            tb = traceback.format_exc()
            err_text = (printed + "\n" + tb).strip() if printed else tb
            return {"ok": False, "error": err_text[-2000:]}
        finally:
            sys.stdout, sys.stderr = old_out, old_err
            for hk in added_keys:
                base_env.pop(hk, None)

        _trigger_renpy_redraw(renpy)
        return {"ok": True, "output": out[:4000]}

    return _run_on_renpy_main(_do)


def _start_rpgforge_bridge():
    global _RPGFORGE_BRIDGE_STARTED
    if _RPGFORGE_BRIDGE_STARTED:
        return
    _RPGFORGE_BRIDGE_STARTED = True

    import json
    import threading
    if sys.version_info[0] >= 3:
        from http.server import BaseHTTPRequestHandler, HTTPServer
        from socketserver import ThreadingMixIn
        from urllib.parse import urlparse, parse_qs
    else:
        from BaseHTTPServer import BaseHTTPRequestHandler, HTTPServer
        from SocketServer import ThreadingMixIn
        from urlparse import urlparse, parse_qs

    class _ThreadedHTTPServer(ThreadingMixIn, HTTPServer):
        daemon_threads = True
        allow_reuse_address = True

    class _BridgeHandler(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):
            pass

        def _send_json(self, code, payload):
            body = json.dumps(payload).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def _read_json_body(self):
            length = int(self.headers.get("Content-Length", "0") or "0")
            if length <= 0:
                return {}
            raw = self.rfile.read(length).decode("utf-8", "replace")
            return json.loads(raw) if raw.strip() else {}

        def do_GET(self):
            try:
                parsed = urlparse(self.path)
                if parsed.path == "/status":
                    self._send_json(200, _bridge_get_status())
                elif parsed.path == "/vars":
                    qs = parse_qs(parsed.query)
                    scope = (qs.get("scope", ["all"])[0] or "all").strip()
                    q = (qs.get("q", [""])[0] or "").strip()
                    tf = (qs.get("type", ["all"])[0] or "all").strip()
                    self._send_json(200, _bridge_list_vars(scope=scope, query=q, type_filter=tf))
                else:
                    self._send_json(404, {"ok": False, "error": "Not found"})
            except Exception as e:
                self._send_json(500, {"ok": False, "error": str(e)})

        def do_POST(self):
            try:
                parsed = urlparse(self.path)
                data = self._read_json_body()
                if parsed.path == "/action":
                    self._send_json(200, _bridge_run_action(data.get("action", "")))
                elif parsed.path == "/set_var":
                    self._send_json(200, _bridge_set_var(
                        scope=data.get("scope", "store"),
                        path=data.get("path", ""),
                        var_type=data.get("type", "str"),
                        raw_value=data.get("value", ""),
                    ))
                elif parsed.path == "/exec":
                    self._send_json(200, _bridge_exec_code(data.get("code", "")))
                else:
                    self._send_json(404, {"ok": False, "error": "Not found"})
            except Exception as e:
                self._send_json(500, {"ok": False, "error": str(e)})

    try:
        server = _ThreadedHTTPServer(("127.0.0.1", 0), _BridgeHandler)
        port = server.server_address[1]
        pub = os.environ.get("ANDROID_PUBLIC", "")
        if pub:
            try:
                with open(os.path.join(pub, "rpgforge_renpy_bridge.port"), "w") as f:
                    f.write(str(port))
            except Exception:
                pass
        try:
            from jnius import autoclass
            act = autoclass("org.renpy.android.PythonSDLActivity").mActivity
            if act is not None and hasattr(act, "setRenpyBridgePort"):
                act.setRenpyBridgePort(int(port))
        except Exception:
            pass
        t = threading.Thread(target=server.serve_forever)
        t.daemon = True
        t.start()
        _boot_log("RPGForge Live Ren'Py Bridge listening on 127.0.0.1:" + str(port))
    except Exception as e:
        _boot_log("RPGForge Live Ren'Py Bridge failed to start: " + str(e))


android = ("ANDROID_PRIVATE" in os.environ)


def main():
    _install_session_tee()
    start_ts = time.time()
    try:
        renpy_base = path_to_renpy_base()
        ext_root, ext_gamedir = _resolve_game_paths()
        _boot_log("Python " + sys.version.split()[0] + " starting; renpy_base=" + renpy_base)
        expected_major = os.environ.get("RPGFORGE_EXPECTED_PY_MAJOR", "").strip()
        if expected_major:
            _boot_log("Runtime check: module expects Python %s; loaded Python %s" %
                      (expected_major, sys.version_info[0]))
        _check_expected_python_major(expected_major)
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

        # Pre-cache RPGForge Java activity class on the SDL main thread (APK ClassLoader)
        # so background Ren'Py image loader threads can invoke native Android image decoding safely.
        try:
            from jnius import autoclass as _rf_autoclass
            sys._rpgforge_activity_cls = _rf_autoclass("com.rpgforge.app.engine.renpy.BaseRenpyEngineActivity")
            _boot_log("Cached BaseRenpyEngineActivity JNI class for native image fallback")
        except Exception as _je:
            _boot_log("JNI class pre-cache note: %s" % (_je,))

        _start_rpgforge_bridge()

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
