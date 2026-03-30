Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

function Get-RepoRoot {
    return (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
}

function Read-LocalProperties {
    param(
        [Parameter(Mandatory)]
        [string]$RepoRoot
    )

    $localPropertiesPath = Join-Path $RepoRoot "local.properties"
    $properties = @{}

    if (-not (Test-Path $localPropertiesPath)) {
        return $properties
    }

    foreach ($line in Get-Content -Path $localPropertiesPath) {
        if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith("#")) {
            continue
        }

        $separatorIndex = $line.IndexOf("=")
        if ($separatorIndex -lt 1) {
            continue
        }

        $key = $line.Substring(0, $separatorIndex).Trim()
        $value = $line.Substring($separatorIndex + 1).Trim()
        $value = $value -replace "\\\\", "\"
        $value = $value -replace "\\:", ":"
        $properties[$key] = $value
    }

    return $properties
}

function Resolve-JavaHome {
    $candidates = @()

    if ($env:JAVA_HOME) {
        $candidates += $env:JAVA_HOME
    }

    $candidates += @(
        "C:\Program Files\Android\Android Studio\jbr",
        "C:\Program Files\Android\Android Studio\jre"
    )

    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        if ($candidate -and (Test-Path (Join-Path $candidate "bin\java.exe"))) {
            return $candidate
        }
    }

    throw "Unable to find a JDK. Install Android Studio or set JAVA_HOME first."
}

function Resolve-AndroidSdkRoot {
    param(
        [Parameter(Mandatory)]
        [string]$RepoRoot
    )

    $properties = Read-LocalProperties -RepoRoot $RepoRoot
    $candidates = @()

    if ($env:ANDROID_SDK_ROOT) {
        $candidates += $env:ANDROID_SDK_ROOT
    }

    if ($env:ANDROID_HOME) {
        $candidates += $env:ANDROID_HOME
    }

    if ($properties.ContainsKey("sdk.dir")) {
        $candidates += $properties["sdk.dir"]
    }

    if ($env:LOCALAPPDATA) {
        $candidates += (Join-Path $env:LOCALAPPDATA "Android\Sdk")
    }

    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        if ($candidate -and (Test-Path (Join-Path $candidate "platform-tools\adb.exe"))) {
            return $candidate
        }
    }

    throw "Unable to find the Android SDK. Set ANDROID_SDK_ROOT or add sdk.dir to local.properties."
}

function Resolve-OutputPath {
    param(
        [Parameter(Mandatory)]
        [object]$Context,
        [Parameter(Mandatory)]
        [string]$Path
    )

    if ([System.IO.Path]::IsPathRooted($Path)) {
        return $Path
    }

    return (Join-Path $Context.RepoRoot $Path)
}

function Initialize-AndroidDevEnv {
    param(
        [switch]$Quiet
    )

    $repoRoot = Get-RepoRoot
    $javaHome = Resolve-JavaHome
    $androidSdkRoot = Resolve-AndroidSdkRoot -RepoRoot $repoRoot
    $gradleWrapper = Join-Path $repoRoot "gradlew.bat"

    if (-not (Test-Path $gradleWrapper)) {
        throw "gradlew.bat is missing. Run Gradle wrapper generation first."
    }

    $gradleUserHome = Join-Path $repoRoot ".gradle-user"
    $tempDir = Join-Path $repoRoot ".codex-tmp"
    $androidHome = Join-Path $repoRoot ".android-home"
    $androidUserHome = Join-Path $androidHome ".android"
    $artifactsDir = Join-Path $repoRoot "artifacts"

    foreach ($path in @($gradleUserHome, $tempDir, $androidHome, $androidUserHome, $artifactsDir)) {
        New-Item -ItemType Directory -Force -Path $path | Out-Null
    }

    $env:JAVA_HOME = $javaHome
    $env:ANDROID_SDK_ROOT = $androidSdkRoot
    $env:ANDROID_HOME = $androidSdkRoot
    $env:ANDROID_USER_HOME = $androidUserHome
    $env:ANDROID_SDK_HOME = $androidHome
    $env:GRADLE_USER_HOME = $gradleUserHome
    $env:TEMP = $tempDir
    $env:TMP = $tempDir
    $env:USERPROFILE = $androidHome
    $env:HOMEDRIVE = [System.IO.Path]::GetPathRoot($androidHome).TrimEnd("\")
    $env:HOMEPATH = $androidHome.Substring($env:HOMEDRIVE.Length)
    $env:PATH = "$javaHome\bin;$androidSdkRoot\platform-tools;$androidSdkRoot\emulator;$env:PATH"

    $context = [pscustomobject]@{
        RepoRoot       = $repoRoot
        JavaHome       = $javaHome
        AndroidSdkRoot = $androidSdkRoot
        AndroidHome    = $androidHome
        GradleWrapper  = $gradleWrapper
        Adb            = Join-Path $androidSdkRoot "platform-tools\adb.exe"
        Emulator       = Join-Path $androidSdkRoot "emulator\emulator.exe"
        ArtifactsDir   = $artifactsDir
        AppId          = "com.claudephone"
        LaunchActivity = "com.claudephone/.MainActivity"
        DebugApk       = Join-Path $repoRoot "app\build\outputs\apk\debug\app-debug.apk"
    }

    if (-not $Quiet) {
        Write-Host "Repo root: $($context.RepoRoot)"
        Write-Host "JAVA_HOME: $($context.JavaHome)"
        Write-Host "ANDROID_SDK_ROOT: $($context.AndroidSdkRoot)"
        Write-Host "ANDROID prefs: $($context.AndroidHome)"
        Write-Host "Gradle wrapper: $($context.GradleWrapper)"
    }

    return $context
}

function Invoke-Gradle {
    param(
        [Parameter(Mandatory)]
        [object]$Context,
        [Parameter(Mandatory)]
        [string[]]$Arguments
    )

    & $Context.GradleWrapper @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle failed: $($Arguments -join ' ')"
    }
}

function Get-ConnectedDevices {
    param(
        [Parameter(Mandatory)]
        [object]$Context
    )

    $rawDevices = & $Context.Adb devices -l 2>$null
    if ($LASTEXITCODE -ne 0) {
        throw "adb devices -l failed."
    }

    $devices = @()
    foreach ($line in $rawDevices) {
        if ([string]::IsNullOrWhiteSpace($line) -or $line.StartsWith("List of devices attached")) {
            continue
        }

        if ($line -match "^(?<serial>\S+)\s+(?<state>device|offline|unauthorized)\b(?<details>.*)$") {
            $devices += [pscustomobject]@{
                Serial  = $matches["serial"]
                State   = $matches["state"]
                Details = $matches["details"].Trim()
            }
        }
    }

    return @($devices)
}

function Assert-DeviceConnected {
    param(
        [Parameter(Mandatory)]
        [object]$Context
    )

    $devices = @(Get-ConnectedDevices -Context $Context | Where-Object { $_.State -eq "device" })
    if ($devices.Count -eq 0) {
        throw "No Android device is connected. Plug in a phone or start an emulator first."
    }

    return $devices
}

function Get-AvdNames {
    param(
        [Parameter(Mandatory)]
        [object]$Context
    )

    if (-not (Test-Path $Context.Emulator)) {
        return @()
    }

    $avds = & $Context.Emulator "-list-avds" 2>$null
    if ($LASTEXITCODE -ne 0) {
        return @()
    }

    return @($avds | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
}

function New-ArtifactPath {
    param(
        [Parameter(Mandatory)]
        [object]$Context,
        [Parameter(Mandatory)]
        [string]$Category,
        [string]$Extension = "log"
    )

    $targetDir = Join-Path $Context.ArtifactsDir $Category
    New-Item -ItemType Directory -Force -Path $targetDir | Out-Null
    $timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
    return (Join-Path $targetDir "$timestamp.$Extension")
}

function Install-DebugApk {
    param(
        [Parameter(Mandatory)]
        [object]$Context
    )

    if (-not (Test-Path $Context.DebugApk)) {
        throw "Debug APK not found at $($Context.DebugApk). Run the build command first."
    }

    & $Context.Adb install -r $Context.DebugApk
    if ($LASTEXITCODE -ne 0) {
        throw "adb install failed for $($Context.DebugApk)."
    }
}
