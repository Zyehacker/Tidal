# -*- mode: python ; coding: utf-8 -*-


a = Analysis(
    ['C:\\Users\\PC\\Documents\\Tidal\\tools\\media_service\\main.py'],
    pathex=[],
    binaries=[],
    datas=[],
    hiddenimports=['winrt.windows.media.control', 'winrt.windows.foundation', 'winrt.windows.foundation.collections', 'winrt.windows.storage.streams', 'dbus_next.aio', 'media.windows', 'media.linux'],
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=[],
    noarchive=False,
    optimize=0,
)
pyz = PYZ(a.pure)

exe = EXE(
    pyz,
    a.scripts,
    a.binaries,
    a.datas,
    [],
    name='tidal-media-service',
    debug=False,
    bootloader_ignore_signals=False,
    strip=False,
    upx=True,
    upx_exclude=[],
    runtime_tmpdir=None,
    console=True,
    disable_windowed_traceback=False,
    argv_emulation=False,
    target_arch=None,
    codesign_identity=None,
    entitlements_file=None,
)
