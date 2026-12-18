# Builds ..\GrocMan-Planung.pdf from the Markdown documents and sketches of the planning folder.
# Needs Node.js (with npm) and Microsoft Edge.
# Usage: .\build-pdf.cmd [-Node <folder containing node.exe>]
# (the .cmd wrapper works even when script execution is disabled; calling this .ps1 directly needs an execution policy that allows it)
param([string]$Node = 'D:\tools\node-v24.22.1-win-x64')

$ErrorActionPreference = 'Stop'
$edge = 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
$planningDir = Split-Path $PSScriptRoot -Parent
$workDir = Join-Path $env:TEMP 'grocman-pdf-build'
$html = Join-Path $workDir 'GrocMan-Planung.html'
$pdf = Join-Path $planningDir 'GrocMan-Planung.pdf'
$markedModule = Join-Path $workDir 'node_modules\marked\lib\marked.esm.js'

New-Item -ItemType Directory -Force $workDir | Out-Null
$env:Path = "$Node;$env:Path"
if (-not (Test-Path $markedModule)) {
    Push-Location $workDir
    try { & npm.cmd install marked --no-audit --no-fund --loglevel=error --prefix $workDir | Out-Null } finally { Pop-Location }
}

& node.exe (Join-Path $PSScriptRoot 'build-html.mjs') $planningDir $html $markedModule
if ($LASTEXITCODE -ne 0) { throw 'HTML build failed' }

if (Test-Path $pdf) { Remove-Item $pdf }
$htmlUrl = 'file:///' + ($html -replace '\\', '/')
$arguments = @('--headless=new', '--disable-gpu', '--no-first-run', '--no-pdf-header-footer',
    "--user-data-dir=`"$(Join-Path $workDir 'profile')`"", '--virtual-time-budget=8000',
    "--print-to-pdf=`"$pdf`"", "`"$htmlUrl`"")
# Edge writes harmless diagnostics ("ERROR: ... pipe name", update service) to the console; keep them in a log instead.
$edgeLog = Join-Path $workDir 'edge.log'
Start-Process -FilePath $edge -ArgumentList $arguments -Wait -WindowStyle Hidden `
    -RedirectStandardError $edgeLog -RedirectStandardOutput (Join-Path $workDir 'edge-out.log')
if (-not (Test-Path $pdf)) { throw "PDF was not created, see $edgeLog" }
Write-Output "Created $pdf ($([math]::Round((Get-Item $pdf).Length / 1MB, 1)) MB)"
