@echo off
rem Starts render.ps1 without changing the PowerShell execution policy of this machine.
rem Usage: render.cmd            (all sketches)
rem        render.cmd W03,A02    (only these)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0render.ps1" %*
