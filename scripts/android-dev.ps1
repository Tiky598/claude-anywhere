[CmdletBinding()]
param(
    [ValidateSet("doctor", "build", "install", "launch", "logcat", "repro")]
    [string]$Command = "doctor",
    [string]$LogPath,
    [switch]$ClearLogcat,
    [switch]$CrashOnly,
    [switch]$SkipBuild,
    [string[]]$GradleArgs = @()
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "android-env.ps1")

$context = Initialize-AndroidDevEnv -Quiet

switch ($Command) {
    "doctor" {
        Write-Host "Android debug environment"
        Write-Host "Repo root: $($context.RepoRoot)"
        Write-Host "JAVA_HOME: $($context.JavaHome)"
        Write-Host "ANDROID_SDK_ROOT: $($context.AndroidSdkRoot)"
        Write-Host "Gradle wrapper: $($context.GradleWrapper)"
        Write-Host "App id: $($context.AppId)"
        Write-Host ""

        Write-Host "Connected devices:"
        try {
            $devices = @(Get-ConnectedDevices -Context $context)
            if ($devices.Count -eq 0) {
                Write-Host "  none"
            } else {
                foreach ($device in $devices) {
                    Write-Host "  $($device.Serial) [$($device.State)] $($device.Details)"
                }
            }
        } catch {
            Write-Host "  adb unavailable: $($_.Exception.Message)"
        }

        Write-Host ""
        Write-Host "Available AVDs:"
        try {
            $avds = @(Get-AvdNames -Context $context)
            if ($avds.Count -eq 0) {
                Write-Host "  none"
            } else {
                foreach ($avd in $avds) {
                    Write-Host "  $avd"
                }
            }
        } catch {
            Write-Host "  emulator unavailable: $($_.Exception.Message)"
        }

        Write-Host ""
        Write-Host "Gradle version:"
        Invoke-Gradle -Context $context -Arguments @("-v")
        break
    }

    "build" {
        Invoke-Gradle -Context $context -Arguments (@(":app:assembleDebug", "--stacktrace", "--no-daemon") + $GradleArgs)
        break
    }

    "install" {
        Assert-DeviceConnected -Context $context | Out-Null
        if (-not $SkipBuild) {
            Invoke-Gradle -Context $context -Arguments (@(":app:assembleDebug", "--stacktrace", "--no-daemon") + $GradleArgs)
        }
        Install-DebugApk -Context $context
        break
    }

    "launch" {
        Assert-DeviceConnected -Context $context | Out-Null
        & $context.Adb shell am start -W -n $context.LaunchActivity
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to launch $($context.LaunchActivity)."
        }
        break
    }

    "logcat" {
        Assert-DeviceConnected -Context $context | Out-Null

        if (-not $LogPath) {
            $LogPath = New-ArtifactPath -Context $context -Category "logcat"
        } else {
            $LogPath = Resolve-OutputPath -Context $context -Path $LogPath
        }

        New-Item -ItemType Directory -Force -Path (Split-Path $LogPath -Parent) | Out-Null

        if ($ClearLogcat) {
            & $context.Adb logcat -c
            if ($LASTEXITCODE -ne 0) {
                throw "Failed to clear logcat."
            }
        }

        Write-Host "Writing logcat to $LogPath"
        if ($CrashOnly) {
            & $context.Adb logcat -v threadtime AndroidRuntime:E System.err:W art:E "*:S" | Tee-Object -FilePath $LogPath
        } else {
            & $context.Adb logcat -v threadtime | Tee-Object -FilePath $LogPath
        }
        break
    }

    "repro" {
        Assert-DeviceConnected -Context $context | Out-Null

        if (-not $SkipBuild) {
            Invoke-Gradle -Context $context -Arguments (@(":app:assembleDebug", "--stacktrace", "--no-daemon") + $GradleArgs)
        }
        Install-DebugApk -Context $context

        & $context.Adb logcat -c
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to clear logcat."
        }

        & $context.Adb shell am force-stop $context.AppId
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to force-stop $($context.AppId)."
        }

        & $context.Adb shell am start -W -n $context.LaunchActivity
        if ($LASTEXITCODE -ne 0) {
            throw "Failed to launch $($context.LaunchActivity)."
        }

        if (-not $LogPath) {
            $LogPath = New-ArtifactPath -Context $context -Category "repro"
        } else {
            $LogPath = Resolve-OutputPath -Context $context -Path $LogPath
        }

        New-Item -ItemType Directory -Force -Path (Split-Path $LogPath -Parent) | Out-Null
        Write-Host "Reproduce the bug now. Press Ctrl+C when finished."
        Write-Host "Writing logcat to $LogPath"

        if ($CrashOnly) {
            & $context.Adb logcat -v threadtime AndroidRuntime:E System.err:W art:E "*:S" | Tee-Object -FilePath $LogPath
        } else {
            & $context.Adb logcat -v threadtime | Tee-Object -FilePath $LogPath
        }
        break
    }
}
