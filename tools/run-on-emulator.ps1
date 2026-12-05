# Запускает эмулятор DomRadar_Phone, собирает и ставит приложение, открывает его.
# Запуск:  powershell -ExecutionPolicy Bypass -File D:\DomRadar\tools\run-on-emulator.ps1
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME        = 'D:\Android\Android Studio\jbr'
$env:ANDROID_HOME     = 'D:\Android\Sdk'
$env:ANDROID_AVD_HOME = 'D:\Android\avd'
$env:GRADLE_USER_HOME = 'D:\Android\.gradle'
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'
$emu = 'D:\Android\Sdk\emulator\emulator.exe'
$root = Split-Path $PSScriptRoot -Parent

if (-not ((& $adb devices) -match 'emulator-\d+\s+device')) {
    Write-Host 'Запускаю эмулятор...'
    Start-Process $emu -ArgumentList '-avd', 'DomRadar_Phone', '-no-snapshot-save', '-gpu', 'auto'
    & $adb wait-for-device
    do { Start-Sleep 2; $boot = (& $adb shell getprop sys.boot_completed 2>$null) } until ($boot -match '1')
}

Write-Host 'Собираю приложение...'
Push-Location $root
& .\gradlew.bat installDebug --console=plain -q
Pop-Location
if ($LASTEXITCODE -ne 0) { throw 'Сборка не удалась' }

& $adb shell am start -n ru.domradar.ufa/.MainActivity | Out-Null
Write-Host 'Готово: ДомРадар Уфа открыт на эмуляторе.'
