# Renders every wireframe registered with scr(...) in screens-*.js to ..\<id>.png using headless Edge.
# Usage: .\render.ps1            (all screens)
#        .\render.ps1 W03,A02    (selected screens)
param([string[]]$Only)

$ErrorActionPreference = 'Stop'
# "-File render.ps1 W03,A02" passes one string, so split it here.
$Only = @($Only | Where-Object { $_ } | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() })
$edge = 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
$source = $PSScriptRoot
$target = Split-Path $source -Parent
$profileDir = Join-Path $env:TEMP 'grocman-wireframe-profile'
$mockUrl = 'file:///' + ((Join-Path $source 'mock.html') -replace '\\', '/')

$pattern = "scr\('(?<id>[WA]\d+)',\s*(?<w>\d+),\s*(?<h>\d+)"
$screens = Get-ChildItem $source -Filter 'screens-*.js' |
    ForEach-Object { [regex]::Matches((Get-Content $_.FullName -Raw -Encoding UTF8), $pattern) } |
    ForEach-Object { [pscustomobject]@{ Id = $_.Groups['id'].Value; W = $_.Groups['w'].Value; H = $_.Groups['h'].Value } }

foreach ($screen in $screens) {
    if ($Only -and $Only -notcontains $screen.Id) { continue }
    $png = Join-Path $target "$($screen.Id).png"
    $arguments = @('--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run', '--force-device-scale-factor=1',
        "--user-data-dir=`"$profileDir`"", "--window-size=$($screen.W),$($screen.H)", '--virtual-time-budget=1500',
        "--screenshot=`"$png`"", "`"$mockUrl`?id=$($screen.Id)`"")
    # Edge writes harmless diagnostics to the console; keep them in a log instead.
    Start-Process -FilePath $edge -ArgumentList $arguments -Wait -WindowStyle Hidden `
        -RedirectStandardError (Join-Path $env:TEMP 'grocman-wireframe-edge.log') -RedirectStandardOutput (Join-Path $env:TEMP 'grocman-wireframe-edge-out.log')
    if (-not (Test-Path $png)) { throw "Sketch $($screen.Id) was not rendered" }
    Write-Output "$($screen.Id) -> $png"
}
