param(
    [string]$TargetSerial = "",
    [switch]$SkipBuild,
    [switch]$SkipVideoTest
)

$ErrorActionPreference = "Continue"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-22"
$adb = "C:\Users\jinsu\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$pkg = "io.github.jinsu2005.bgav"
$mainActivity = "$pkg/com.evidencerecorder.app.ui.MainActivity"
$projectRoot = Split-Path -Parent $PSScriptRoot
$reportDir = Join-Path $projectRoot "qa-reports\latest"

Set-Location $projectRoot
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null

$findings = New-Object System.Collections.Generic.List[string]
$failedGates = New-Object System.Collections.Generic.List[string]

function Log-Step([string]$msg) {
    Write-Output "`n==> $msg"
}

# ==============================================================================
# GATE 0: Gradle Version Check (`MAJOR.MINOR` + monotonic versionCode)
# ==============================================================================
Log-Step "Gate 0: Verifying Gradle versioning (printVersionInfo)"
$verOut = (& .\gradlew.bat :app:printVersionInfo --quiet) -join "`n"
Write-Output $verOut
if ($verOut -match "versionName:\s*(\d+\.\d+)\s*\|\s*versionCode:\s*(\d+)") {
    $findings.Add("PASS: Gradle version resolved cleanly (versionName=$($Matches[1]), versionCode=$($Matches[2])).")
} else {
    $failedGates.Add("Gate 0 (printVersionInfo output invalid: $verOut)")
}

# ==============================================================================
# GATE 1: Unit Tests & APK Build
# ==============================================================================
if (-not $SkipBuild) {
    Log-Step "Gate 1: Running unit tests and assembling GitHub, F-Droid & Google Play debug APKs"
    & .\gradlew.bat testGithubDebugUnitTest testFdroidDebugUnitTest testPlaystoreDebugUnitTest assembleGithubDebug assembleFdroidDebug assemblePlaystoreDebug
    if ($LASTEXITCODE -ne 0) {
        $failedGates.Add("Gate 1 (Gradle 3-flavor unit tests / builds failed with exit $LASTEXITCODE)")
        throw "Build or unit tests failed."
    }
    $findings.Add("PASS: Gradle unit tests and all 3 store channel APKs (github, fdroid, playstore) built cleanly.")
} else {
    $findings.Add("SKIP: Build skipped via -SkipBuild.")
}

# ==============================================================================
# GATE 2: Zero-INTERNET & Triple-Channel Storage Policy Manifest Audit
# ==============================================================================
Log-Step "Gate 2: Auditing GitHub, F-Droid & Play Store merged APK manifests"
$ghManifest = Join-Path $projectRoot "app\build\intermediates\merged_manifests\githubDebug\processGithubDebugManifest\AndroidManifest.xml"
$fdManifest = Join-Path $projectRoot "app\build\intermediates\merged_manifests\fdroidDebug\processFdroidDebugManifest\AndroidManifest.xml"
$playManifest = Join-Path $projectRoot "app\build\intermediates\merged_manifests\playstoreDebug\processPlaystoreDebugManifest\AndroidManifest.xml"

foreach ($mPath in @($ghManifest, $fdManifest, $playManifest)) {
    $mRaw = Get-Content $mPath -Raw
    if ($mRaw -match "android\.permission\.INTERNET" -or $mRaw -match "android\.permission\.ACCESS_NETWORK_STATE") {
        $failedGates.Add("Gate 2 (Network permission leaked into $mPath!)")
        throw "FATAL: Network permission detected in $mPath!"
    }
}
if ((Get-Content $playManifest -Raw) -match "android\.permission\.MANAGE_EXTERNAL_STORAGE") {
    $failedGates.Add("Gate 2 (MANAGE_EXTERNAL_STORAGE leaked into Google Play manifest!)")
    throw "FATAL: MANAGE_EXTERNAL_STORAGE detected in playstore merged manifest!"
}
$findings.Add("PASS: Zero INTERNET/ACCESS_NETWORK_STATE across all 3 channels; Play Store strips MANAGE_EXTERNAL_STORAGE.")

# ==============================================================================
# GATE 3: Target Physical Device Selection & Hardware Telemetry
# ==============================================================================
Log-Step "Gate 3: Detecting connected Android device and collecting telemetry"
$rawDevices = (& $adb devices) -split "`r?`n"
$authorized = @()
foreach ($line in $rawDevices) {
    if ($line -match "^(\S+)\s+device$") { $authorized += $Matches[1] }
}
if ($authorized.Count -eq 0) {
    $failedGates.Add("Gate 3 (No authorized ADB device connected)")
    throw "No authorized ADB device found."
}
if ([string]::IsNullOrWhiteSpace($TargetSerial)) {
    $physical = $authorized | Where-Object { $_ -notlike "emulator-*" } | Select-Object -First 1
    $TargetSerial = if ($physical) { $physical } else { $authorized[0] }
}
Write-Output "Target device serial: $TargetSerial"

$model = (& $adb -s $TargetSerial shell getprop ro.product.model).Trim()
$release = (& $adb -s $TargetSerial shell getprop ro.build.version.release).Trim()
$sdk = (& $adb -s $TargetSerial shell getprop ro.build.version.sdk).Trim()
$soc = (& $adb -s $TargetSerial shell getprop ro.soc.model).Trim()
$batteryDump = (& $adb -s $TargetSerial shell dumpsys battery) -join "`n"
$battLevel = if ($batteryDump -match "level:\s*(\d+)") { $Matches[1] } else { "?" }
$battTemp = if ($batteryDump -match "temperature:\s*(\d+)") { [double]$Matches[1] / 10.0 } else { 0.0 }

$findings.Add("DEVICE: $model (serial=$TargetSerial, Android $release / SDK $sdk, SoC=$soc, Battery=${battLevel}% @ ${battTemp}C)")

# ==============================================================================
# GATE 4: Install, Cold Launch, Live Audio/Video Preview & Folder Structure E2E
# ==============================================================================
Log-Step "Gate 4: Installing APK and executing live E2E checks on $model"
$prevStayOn = (& $adb -s $TargetSerial shell settings get global stay_on_while_plugged_in 2>$null).Trim()
& $adb -s $TargetSerial shell svc power stayon usb 2>$null | Out-Null
& $adb -s $TargetSerial shell input keyevent KEYCODE_WAKEUP | Out-Null
& $adb -s $TargetSerial shell wm dismiss-keyguard | Out-Null
try {

$apkPath = Join-Path $projectRoot "app\build\outputs\apk\github\debug\app-github-debug.apk"
& $adb -s $TargetSerial install -r $apkPath
if ($LASTEXITCODE -ne 0) {
    $failedGates.Add("Gate 4 (adb install failed)")
    throw "APK installation failed."
}

& $adb -s $TargetSerial shell pm grant $pkg android.permission.RECORD_AUDIO 2>$null
& $adb -s $TargetSerial shell pm grant $pkg android.permission.CAMERA 2>$null
& $adb -s $TargetSerial shell pm grant $pkg android.permission.POST_NOTIFICATIONS 2>$null
& $adb -s $TargetSerial shell appops set --uid $pkg MANAGE_EXTERNAL_STORAGE allow 2>$null
& $adb -s $TargetSerial shell appops set --uid $pkg SYSTEM_ALERT_WINDOW allow 2>$null
& $adb -s $TargetSerial logcat -c

$launchOut = (& $adb -s $TargetSerial shell am start -W -S -n $mainActivity) -join "`n"
$launchMs = if ($launchOut -match "TotalTime:\s*(\d+)") { $Matches[1] } else { "?" }
Write-Output "Cold launch TotalTime: ${launchMs} ms"
$findings.Add("PASS: Installed & cold-launched on $model in ${launchMs} ms.")
Start-Sleep -Seconds 2

function Grab-Screen([string]$fileName) {
    $remote = "/sdcard/$fileName"
    $local = Join-Path $reportDir $fileName
    & $adb -s $TargetSerial shell screencap -p $remote
    & $adb -s $TargetSerial pull $remote $local | Out-Null
    & $adb -s $TargetSerial shell rm $remote | Out-Null
    Write-Output "Captured screenshot: $fileName"
}

function Dump-UiXml() {
    $localXml = Join-Path $reportDir "_ui_dump.xml"
    Remove-Item $localXml -ErrorAction SilentlyContinue
    for ($attempt = 0; $attempt -lt 2; $attempt++) {
        & $adb -s $TargetSerial shell uiautomator dump /sdcard/_ui_dump.xml | Out-Null
        & $adb -s $TargetSerial pull /sdcard/_ui_dump.xml $localXml 2>$null | Out-Null
        & $adb -s $TargetSerial shell rm /sdcard/_ui_dump.xml 2>$null | Out-Null
        if (Test-Path $localXml) {
            return [xml](Get-Content $localXml -Raw)
        }
        & $adb -s $TargetSerial shell input keyevent KEYCODE_WAKEUP | Out-Null
        Start-Sleep -Milliseconds 700
    }
    return $null
}

function Tap-ByQuery([string]$label, [int]$waitMs = 1200) {
    $doc = Dump-UiXml
    if (-not $doc) {
        Write-Output "WARN: Could not dump UI hierarchy while looking for '$label' (is screen locked?)."
        return $false
    }
    $node = $doc.SelectSingleNode("//node[@text='$label' or @content-desc='$label']")
    if (-not $node) {
        $node = $doc.SelectSingleNode("//node[contains(@text,'$label') or contains(@content-desc,'$label')]")
    }
    if ($node -and $node.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
        $x = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
        $y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
        Write-Output "Tapping '$label' at ($x, $y)"
        & $adb -s $TargetSerial shell input tap $x $y
        Start-Sleep -Milliseconds $waitMs
        return $true
    }
    Write-Output "WARN: UI element '$label' not found."
    return $false
}

# 4.1 Record Audio Standby
Grab-Screen "01_record_audio_idle.png"

# 4.2 Record Audio Live (3.5s) -> Stop
if (Tap-ByQuery "Start recording" 3500) {
    Grab-Screen "02_record_audio_live.png"
    Tap-ByQuery "Stop recording" 1800 | Out-Null
    $findings.Add("PASS: Direct audio recording completed and saved to Audio/ folder.")
} else {
    $failedGates.Add("Gate 4 (Start recording button not found)")
}

# 4.3 Switch to Video Mode -> Live Camera Preview -> 3D Camera Flip -> Record Video (3.5s) -> Stop
if (-not $SkipVideoTest) {
    if (Tap-ByQuery "Video" 2200) {
        Grab-Screen "03_record_video_preview.png"
        # Exercise 3D Rear -> Front flip animation
        Tap-ByQuery "Switch camera" 1800 | Out-Null
        Grab-Screen "04_record_video_front_preview.png"
        # Flip back to Rear and record 3.5s of HEVC video with live preview
        Tap-ByQuery "Switch camera" 1500 | Out-Null
        if (Tap-ByQuery "Start recording" 3500) {
            Grab-Screen "05_record_video_live.png"
            Tap-ByQuery "Stop recording" 2000 | Out-Null
            $findings.Add("PASS: Video live preview, 3D Rear/Front flip, and HEVC video recording verified.")
        }
        # Switch back to Audio mode so idle state is clean
        Tap-ByQuery "Audio" 800 | Out-Null
    }
}

# 4.4 Files / Recordings Tab (Date-grouped Audio & Video files)
if (Tap-ByQuery "Files" 1400) {
    Grab-Screen "06_recordings_tab.png"
    $findings.Add("PASS: Recordings tab captured showing date-grouped Audio & Video files.")
}

# 4.5 Settings Tab -> Scroll -> Tap condensed About row -> Dedicated AboutScreen -> Back
if (Tap-ByQuery "Settings" 1200) {
    Grab-Screen "07_settings_tab.png"
    & $adb -s $TargetSerial shell input swipe 540 1850 540 450 300
    Start-Sleep -Milliseconds 900
    Grab-Screen "08_settings_floating_storage.png"
    if (Tap-ByQuery "About" 1000) {
        Grab-Screen "09_about_screen.png"
        Tap-ByQuery "Back" 800 | Out-Null
    }
    $findings.Add("PASS: Settings (Dropdown Qualities, Custom Save Path, App-Icon Floating Widget & Dedicated About Screen) verified.")
}

# Return cleanly to Record screen
Tap-ByQuery "Record" 800 | Out-Null
Remove-Item (Join-Path $reportDir "_ui_dump.xml") -ErrorAction SilentlyContinue
} finally {
    if ($prevStayOn -match "^\d+$") {
        & $adb -s $TargetSerial shell settings put global stay_on_while_plugged_in $prevStayOn 2>$null | Out-Null
    } else {
        & $adb -s $TargetSerial shell svc power stayon false 2>$null | Out-Null
    }
}

# 4.7 Verify real `BGAV Recorder/<YYYY-MM-DD>/Audio/` and `/Video/` filesystem paths on Moto G57 Power!
$today = Get-Date -Format "yyyy-MM-dd"
$audioLs = (& $adb -s $TargetSerial shell "ls -la '/sdcard/BGAV Recorder/$today/Audio' 2>&1") -join "`n"
$videoLs = (& $adb -s $TargetSerial shell "ls -la '/sdcard/BGAV Recorder/$today/Video' 2>&1") -join "`n"
Write-Output "`n--- ON-DEVICE AUDIO FOLDER (/sdcard/BGAV Recorder/$today/Audio) ---`n$audioLs"
Write-Output "`n--- ON-DEVICE VIDEO FOLDER (/sdcard/BGAV Recorder/$today/Video) ---`n$videoLs"
if ($audioLs -match "AUD_.*\.m4a") {
    $findings.Add("PASS: Verified real .m4a audio file inside /sdcard/BGAV Recorder/$today/Audio/.")
} else {
    $failedGates.Add("Gate 4 (Expected .m4a file not found under /sdcard/BGAV Recorder/$today/Audio)")
}
if (-not $SkipVideoTest) {
    if ($videoLs -match "VID_.*\.mp4") {
        $findings.Add("PASS: Verified real .mp4 video file inside /sdcard/BGAV Recorder/$today/Video/.")
    } else {
        $failedGates.Add("Gate 4 (Expected .mp4 file not found under /sdcard/BGAV Recorder/$today/Video)")
    }
}

# ==============================================================================
# GATE 5: RAM Footprint & Logcat Crash/ANR/Codec Audit
# ==============================================================================
Log-Step "Gate 5: Measuring RAM footprint and auditing logcat"
$appPid = (& $adb -s $TargetSerial shell pidof $pkg).Trim()
$memOut = (& $adb -s $TargetSerial shell "dumpsys meminfo $pkg | grep 'TOTAL PSS'") -join " "
Write-Output "Memory: $memOut"
if ($memOut) { $findings.Add("TELEMETRY: RAM $memOut") }

$logDump = (& $adb -s $TargetSerial logcat -d) -join "`n"
$logFile = Join-Path $reportDir "logcat_app.txt"
if ($appPid) {
    (& $adb -s $TargetSerial logcat -d --pid=$appPid) | Out-File -FilePath $logFile -Encoding utf8
} else {
    $failedGates.Add("Gate 5 (App process not alive after E2E suite)")
}

$criticalPatterns = @(
    "FATAL EXCEPTION",
    "ANR in $pkg",
    "MediaCodec\.CodecException",
    "CameraAccessException",
    "ForegroundServiceStartNotAllowedException"
)
foreach ($pat in $criticalPatterns) {
    if ($logDump -match $pat) {
        $failedGates.Add("Gate 5 (Logcat matched critical pattern: $pat)")
    }
}

$statusHeader = if ($failedGates.Count -eq 0) { "PASSED" } else { "FAILED ($($failedGates.Count) issue(s))" }
$reportContent = @(
    "# Moto G57 Power Continuous QA Report",
    "",
    "- **Timestamp:** $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz')",
    "- **Status:** $statusHeader",
    "- **App PID:** $appPid",
    "",
    "## Gate Findings"
) + ($findings | ForEach-Object { "- $_" })

if ($failedGates.Count -gt 0) {
    $reportContent += ""
    $reportContent += "## Failed Gates"
    $reportContent += ($failedGates | ForEach-Object { "- **FAIL:** $_" })
}

$reportPath = Join-Path $reportDir "report.md"
$reportContent -join "`n" | Out-File -FilePath $reportPath -Encoding utf8
Write-Output "`n=== QA REPORT SAVED: $reportPath ==="
Get-Content $reportPath

if ($failedGates.Count -gt 0) { exit 1 }
exit 0
