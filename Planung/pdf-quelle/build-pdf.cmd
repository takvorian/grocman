@echo off
rem Starts build-pdf.ps1 without changing the PowerShell execution policy of this machine.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-pdf.ps1" %*
