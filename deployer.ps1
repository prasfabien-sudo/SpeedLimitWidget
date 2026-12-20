<#
.SYNOPSIS
Compile et installe SpeedLimitWidget sur un mobile ou un emulateur Android.

.DESCRIPTION
Sans parametre, le script compile l'APK de debogage puis l'installe sur
l'appareil Android detecte (mobile ou emulateur).

Options :
  -Build      compilation seule (gradlew assembleDebug)
  -Deploy     installation seule de l'APK deja compile
  -Launch     ouvre l'application apres installation
  -Clean      lance gradlew clean avant la compilation
  -Target     Demander (defaut) | Mobile | Emulateur
  -Serial     numero de serie ADB a utiliser (prioritaire sur -Target),
              par exemple 192.168.1.22:44671 pour un mobile en Wi-Fi
  -SdkPath    chemin du SDK Android
              (defaut : %LOCALAPPDATA%\DobsonAndroidTools\Android\Sdk)
  -ApkPath    chemin d'un APK a installer
  -Diagnose   diagnostic lecture seule (SDK, ADB, appareils, APK, Java)

La compilation est journalisee dans deployer-build.log.

.EXAMPLES
  .\deployer.ps1
  .\deployer.ps1 -Build
  .\deployer.ps1 -Deploy -Target Emulateur
  .\deployer.ps1 -Deploy -Serial 192.168.1.22:44671 -Launch
  .\deployer.ps1 -Launch
  .\deployer.ps1 -Clean -Launch
  .\deployer.ps1 -Diagnose
#>
[CmdletBinding()]
param(
    [string]$SdkPath = (Join-Path $env:LOCALAPPDATA 'DobsonAndroidTools\Android\Sdk'),
    [string]$ApkPath,
    [switch]$Build,
    [switch]$Deploy,
    [switch]$Launch,
    [switch]$Clean,
    [string]$Target = 'Demander',
    [string]$Serial,
    [switch]$Diagnose
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$buildLog = Join-Path $projectRoot 'deployer-build.log'

function Get-DefaultApkPath {
    return Join-Path $projectRoot 'app\build\outputs\apk\debug\app-debug.apk'
}

function Resolve-Adb {
    $adb = Join-Path $SdkPath 'platform-tools\adb.exe'
    if (-not (Test-Path -LiteralPath $adb)) {
        throw "ADB introuvable : $adb. Utiliser -SdkPath pour preciser le SDK Android."
    }
    return $adb
}

function Get-Devices {
    param([string]$Adb)
    $lines = & $Adb devices 2>$null
    $serials = @()
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+device$') {
            $serials += $Matches[1]
        }
    }
    return $serials
}

function Invoke-Build {
    param([string]$Sdk, [bool]$DoClean)

    $gradlew = Join-Path $projectRoot 'gradlew.bat'
    if (-not (Test-Path -LiteralPath $gradlew)) {
        throw "Wrapper Gradle introuvable : $gradlew"
    }

    $previousErrorAction = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    Push-Location $projectRoot
    try {
        $env:ANDROID_HOME = $Sdk
        $env:ANDROID_SDK_ROOT = $Sdk

        $log = @()
        if ($DoClean) {
            $log += '### gradlew clean'
            $log += (& $gradlew clean 2>&1 | ForEach-Object { "$_" })
            if ($LASTEXITCODE -ne 0) {
                $log | Set-Content -LiteralPath $buildLog -Encoding UTF8
                throw "Echec de gradlew clean (code $LASTEXITCODE). Journal : $buildLog"
            }
        }

        $log += '### gradlew assembleDebug'
        $log += (& $gradlew assembleDebug 2>&1 | ForEach-Object { "$_" })
        $exitCode = $LASTEXITCODE
        $log | Set-Content -LiteralPath $buildLog -Encoding UTF8
        $log | Select-Object -Last 12 | ForEach-Object { Write-Host $_ }

        if ($exitCode -ne 0) {
            throw "Echec de la compilation Gradle (code $exitCode). Journal : $buildLog"
        }
    } finally {
        Pop-Location
        $ErrorActionPreference = $previousErrorAction
    }
}

function Select-DeviceSerial {
    param([string]$Adb, [string]$RequestedTarget)

    $devices = @(Get-Devices -Adb $Adb)
    if ($devices.Count -eq 0) {
        throw "Aucun appareil Android detecte. Brancher un mobile (debogage USB actif) ou demarrer un emulateur."
    }

    $mode = $RequestedTarget.ToLowerInvariant()
    if ($mode -eq 'mobile') {
        $devices = @($devices | Where-Object { $_ -notlike 'emulator-*' })
    } elseif ($mode -eq 'emulateur' -or $mode -eq 'emulator') {
        $devices = @($devices | Where-Object { $_ -like 'emulator-*' })
    }

    if ($devices.Count -eq 0) {
        throw "Aucun appareil correspondant a la cible '$RequestedTarget'."
    }
    if ($devices.Count -eq 1) {
        return $devices[0]
    }

    Write-Host 'Plusieurs appareils detectes :'
    for ($index = 0; $index -lt $devices.Count; $index++) {
        Write-Host ("  {0}. {1}" -f ($index + 1), $devices[$index])
    }
    $choice = Read-Host "Numero de l'appareil a utiliser"
    $number = 0
    if (-not [int]::TryParse($choice, [ref]$number) -or $number -lt 1 -or $number -gt $devices.Count) {
        throw 'Choix invalide.'
    }
    return $devices[$number - 1]
}

try {
    if ($Diagnose) {
        $sdkState = if (Test-Path -LiteralPath $SdkPath) { 'present' } else { 'absent' }
        Write-Host "SDK Android   : $SdkPath ($sdkState)"
        $adb = Join-Path $SdkPath 'platform-tools\adb.exe'
        $adbState = if (Test-Path -LiteralPath $adb) { 'present' } else { 'absent' }
        Write-Host "ADB           : $adb ($adbState)"
        if (Test-Path -LiteralPath $adb) {
            $devices = @(Get-Devices -Adb $adb)
            $deviceText = if ($devices.Count -gt 0) { $devices -join ', ' } else { 'aucun' }
            Write-Host "Appareils     : $deviceText"
        }
        $apk = if ($ApkPath) { $ApkPath } else { Get-DefaultApkPath }
        $apkState = if (Test-Path -LiteralPath $apk) { 'present' } else { 'absent' }
        Write-Host "APK debug     : $apk ($apkState)"
        $java = Get-Command java -ErrorAction SilentlyContinue
        $javaText = if ($java) { $java.Source } else { 'introuvable dans PATH' }
        Write-Host "Java          : $javaText"
        exit 0
    }

    $doBuild = $Build -or (-not $Build -and -not $Deploy)
    $doDeploy = $Deploy -or (-not $Build -and -not $Deploy)

    if ($doBuild) {
        Write-Host "Compilation de l'APK debug..."
        Invoke-Build -Sdk $SdkPath -DoClean ([bool]$Clean)
        Write-Host 'Compilation terminee.'
    }

    if ($doDeploy) {
        $apk = if ($ApkPath) { $ApkPath } else { Get-DefaultApkPath }
        if (-not (Test-Path -LiteralPath $apk)) {
            throw "APK introuvable : $apk. Lancer d'abord .\deployer.ps1 -Build."
        }

        $adb = Resolve-Adb
        if ($Serial) {
            $serial = $Serial
        } else {
            $serial = Select-DeviceSerial -Adb $adb -RequestedTarget $Target
        }
        Write-Host "Installation sur $serial..."
        $installOutput = & $adb -s $serial install -r $apk 2>&1
        $installExitCode = $LASTEXITCODE
        $installOutput | ForEach-Object { Write-Host "$_" }
        if ($installExitCode -ne 0) {
            throw "Echec de l'installation (code $installExitCode)."
        }

        if ($Launch) {
            & $adb -s $serial shell am start -n 'fr.speedlimitwidget/.MainActivity' | Out-Null
            if ($LASTEXITCODE -ne 0) {
                throw "Echec de l'ouverture de l'application (code $LASTEXITCODE)."
            }
            Write-Host 'Application ouverte.'
        }
    }
} catch {
    Write-Host "Erreur : $($_.Exception.Message)"
    exit 1
}
exit 0
