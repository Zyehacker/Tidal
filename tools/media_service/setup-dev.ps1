$ErrorActionPreference = 'Stop'
py -3.11 -m venv (Join-Path $PSScriptRoot '.venv')
& (Join-Path $PSScriptRoot '.venv\Scripts\python.exe') -m pip install -r (Join-Path $PSScriptRoot 'requirements.txt')
