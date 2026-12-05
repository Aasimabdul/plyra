# Tests the zipped package with a clean PATH, so nothing from MSYS2 or a developer toolchain can be used.
param([string]$Zip, [string]$Fixtures)
$ErrorActionPreference = 'Stop'
$root = Join-Path $env:RUNNER_TEMP 'clean'
Expand-Archive -Path $Zip -DestinationPath $root
$exe = (Get-ChildItem -Path $root -Recurse -Filter plyra.exe | Select-Object -First 1).FullName
$fx = (Resolve-Path $Fixtures).Path
$env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
$env:QT_PLUGIN_PATH = ''
$env:VLC_PLUGIN_PATH = ''
$failed = $false

foreach ($name in 'plyra_multi.mkv', 'plyra_hevc.mp4', 'plyra_vp9.webm', 'plyra_external.mp3') {
    $report = Join-Path $root "$name.txt"
    $p = Start-Process -FilePath $exe -ArgumentList '--selftest', "`"$fx\$name`"", "`"$report`"", "`"$fx\external.srt`"" -PassThru
    if (-not $p.WaitForExit(90000)) { $p.Kill(); Write-Host "FAIL $name timed out (a missing DLL dialog would do this)"; $failed = $true; continue }
    $text = if (Test-Path $report) { Get-Content $report -Raw } else { "no report, exit code $($p.ExitCode)" }
    Write-Host "RESULT $name $text"
    if ($p.ExitCode -ne 0) { $failed = $true }
}

# Normal GUI start: window appears, titled with the file, and closes cleanly.
$p = Start-Process -FilePath $exe -ArgumentList "`"$fx\plyra_multi.mkv`"" -PassThru
Start-Sleep -Seconds 10
$p.Refresh()
Write-Host "RESULT gui alive=$(-not $p.HasExited) title='$($p.MainWindowTitle)'"
if ($p.HasExited -or $p.MainWindowTitle -notmatch 'Plyra') { $failed = $true }
if (-not $p.HasExited) {
    [void]$p.CloseMainWindow()
    if (-not $p.WaitForExit(15000)) { Write-Host 'FAIL gui did not exit'; $p.Kill(); $failed = $true } else { Write-Host "RESULT gui exit=$($p.ExitCode)" }
}
if ($failed) { exit 1 }
