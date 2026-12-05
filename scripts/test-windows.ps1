# Tests the zipped package with a clean PATH, so nothing from MSYS2 or a developer toolchain can be used.
param([string]$Zip, [string]$Fixtures)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes
$root = Join-Path $env:RUNNER_TEMP 'clean'
Expand-Archive -Path $Zip -DestinationPath $root
$exe = (Get-ChildItem -Path $root -Recurse -Filter plyra.exe | Select-Object -First 1).FullName
$fx = (Resolve-Path $Fixtures).Path
$env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
$env:QT_PLUGIN_PATH = ''
$env:VLC_PLUGIN_PATH = ''
$failed = $false

# Prints the text of every window a process shows, so an error dialog is explained in the log.
function Show-Windows([int]$ProcessId) {
    $auto = [System.Windows.Automation.AutomationElement]
    $mine = New-Object System.Windows.Automation.PropertyCondition($auto::ProcessIdProperty, $ProcessId)
    foreach ($window in $auto::RootElement.FindAll('Children', $mine)) {
        Write-Host "WINDOW '$($window.Current.Name)' class=$($window.Current.ClassName)"
        foreach ($child in $window.FindAll('Descendants', [System.Windows.Automation.Condition]::TrueCondition)) {
            if ($child.Current.Name) { Write-Host "  TEXT $($child.Current.Name)" }
        }
    }
}

foreach ($name in 'plyra_multi.mkv', 'plyra_hevc.mp4', 'plyra_vp9.webm', 'plyra_external.mp3') {
    $report = Join-Path $root "$name.txt"
    $log = Join-Path $root "$name.log"
    $p = Start-Process -FilePath $exe -ArgumentList '--selftest', "`"$fx\$name`"", "`"$report`"", "`"$fx\external.srt`"" -PassThru -RedirectStandardError $log
    $null = $p.Handle  # keeps the handle so ExitCode stays readable
    if (-not $p.WaitForExit(60000)) {
        Write-Host "FAIL $name timed out"
        Show-Windows $p.Id
        $p.Kill()
        Get-Content $log -ErrorAction SilentlyContinue | Select-Object -First 40
        $failed = $true
        break
    }
    $text = if (Test-Path $report) { Get-Content $report -Raw } else { "no report, exit code $($p.ExitCode)" }
    Write-Host "RESULT $name $text"
    if ($p.ExitCode -ne 0) { $failed = $true; Get-Content $log -ErrorAction SilentlyContinue | Select-Object -First 40 }
}

# Normal GUI start: window appears, titled with the file, and closes cleanly.
$p = Start-Process -FilePath $exe -ArgumentList "`"$fx\plyra_multi.mkv`"" -PassThru
$null = $p.Handle
Start-Sleep -Seconds 10
$p.Refresh()
Write-Host "RESULT gui alive=$(-not $p.HasExited) title='$($p.MainWindowTitle)'"
# A picture of the running window, printed into the log so it can be reviewed.
try {
    Add-Type -AssemblyName System.Windows.Forms, System.Drawing
    $area = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    $full = New-Object System.Drawing.Bitmap($area.Width, $area.Height)
    [System.Drawing.Graphics]::FromImage($full).CopyFromScreen($area.Location, [System.Drawing.Point]::Empty, $area.Size)
    $small = New-Object System.Drawing.Bitmap($full, 840, [int](840 * $area.Height / $area.Width))
    $stream = New-Object System.IO.MemoryStream
    $small.Save($stream, [System.Drawing.Imaging.ImageFormat]::Jpeg)
    Write-Host "SHOT windows-gui $([Convert]::ToBase64String($stream.ToArray()))"
} catch { Write-Host "screenshot unavailable: $_" }
if ($p.HasExited -or $p.MainWindowTitle -notmatch 'Plyra') { $failed = $true; if (-not $p.HasExited) { Show-Windows $p.Id } }
if (-not $p.HasExited) {
    [void]$p.CloseMainWindow()
    if (-not $p.WaitForExit(15000)) { Write-Host 'FAIL gui did not exit'; $p.Kill(); $failed = $true } else { Write-Host "RESULT gui exit=$($p.ExitCode)" }
}
if ($failed) { exit 1 }
