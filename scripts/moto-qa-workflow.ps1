param(
    [string]$TargetSerial = "",
    [switch]$SkipBuild,
    [switch]$SkipVideoTest
)

$ErrorActionPreference = "Continue"
$env:JAVA_HOME = "C:\Program Files\Java\jdk-22"
$adb = "C:\Users\jinsu\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$pkg = "com.evidencerecorder.app"
$mainActivity = "$pkg/.ui.MainActivity"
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
    Log-Step "Gate 1: Running unit tests and assembling debug APK"
    & .\gradlew.bat testDebugUnitTest assembleDebug
    if ($LASTEXITCODE -ne 0) {
        $failedGates.Add("Gate 1 (Gradle testDebugUnitTest / assembleDebug failed with exit $LASTEXITCODE)")
        throw "Build or unit tests failed."
    }
    $findings.Add("PASS: Gradle unit tests and debug APK build succeeded.")
} else {
    $findings.Add("SKIP: Build skipped via -SkipBuild.")
}

# ==============================================================================
# GATE 2: Zero-INTERNET Merged Manifest Audit
# ==============================================================================
Log-Step "Gate 2: Auditing merged APK manifest for zero network permissions"
$mergedManifest = Join-Path $projectRoot "app\build\intermediates\merged_manifests\debug\processDebugManifest\AndroidManifest.xml"
$manifestRaw = Get-Content $mergedManifest -Raw
if ($manifestRaw -match "android\.permission\.INTERNET" -or $manifestRaw -match "android\.permission\.ACCESS_NETWORK_STATE") {
    $failedGates.Add("Gate 2 (Network permission leaked into merged manifest!)")
    throw "FATAL: Network permission detected in merged AndroidManifest.xml!"
}
$findings.Add("PASS: Merged APK manifest has zero INTERNET and zero ACCESS_NETWORK_STATE permissions.")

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
