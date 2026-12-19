#!/usr/bin/env python3
"""Small host-side regression checks for the Ren'Py cross-version bootloader."""
import importlib.util
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BOOTLOADER = ROOT / "app/src/main/assets/renpy_main.py"
spec = importlib.util.spec_from_file_location("rpgforge_renpy_main", str(BOOTLOADER))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

# Legacy game scripts use time.clock(); Python 3.8+ removed it.
assert callable(getattr(time, "clock", None)), "legacy time.clock compatibility alias missing"

# Correct module/runtime combinations are allowed.
module._check_expected_python_major("2", 2)
module._check_expected_python_major("3", 3)
module._check_expected_python_major("", 3)

# The exact mixed-runtime condition from the report must stop before game scripts execute.
try:
    module._check_expected_python_major("2", 3)
except RuntimeError as error:
    message = str(error)
    assert "expects Python 2" in message and "loaded Python 3" in message
else:
    raise AssertionError("Python 2 module accepted a Python 3 interpreter")

print("PASS: time.clock is available to legacy scripts")
print("PASS: Ren'Py module/Python ABI mismatch is rejected with a direct diagnostic")
print("RESULT: ALL PASS")
