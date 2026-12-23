"""Reproducible sidecar packaging entry point (run with pinned PyInstaller)."""
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
subprocess.run([
    sys.executable, "-m", "PyInstaller", "--clean", "--noconfirm", "--onefile",
    "--name", "tidal-media-service", "--hidden-import", "winrt.windows.media.control",
    "--hidden-import", "winrt.windows.foundation", "--hidden-import", "winrt.windows.foundation.collections",
    "--hidden-import", "winrt.windows.storage.streams",
    "--hidden-import", "dbus_next.aio", "--hidden-import", "media.windows",
    "--hidden-import", "media.linux", str(ROOT / "main.py")
], cwd=ROOT, check=True)
