# Instala o APK debug do Bot Sobrevivente e liga a acessibilidade via adb.
$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$apk = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"
$svc = "com.matheus.bot/com.matheus.bot.BotAccessibilityService"

# Acha o adb (mesmos caminhos do bot.ps1).
$adb = @(
    (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
    "D:\Games_D_foder\Android\Sdk\platform-tools\adb.exe",
    $(if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" })
) | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -First 1
if (-not $adb) { $adb = (Get-Command adb -ErrorAction SilentlyContinue).Source }
if (-not $adb) { throw "ADB não encontrado. Instale o Android SDK Platform-Tools ou configure o PATH." }

if (-not (Test-Path -LiteralPath $apk)) { throw "APK não encontrado: $apk. Compile o projeto antes (bot.ps1 start)." }

# Escolhe o dispositivo (se só um, usa direto).
$lines = & $adb devices
$devices = @(foreach ($line in $lines) { if ($line -match '^([^\s]+)\s+device$') { $Matches[1] } })
if ($devices.Count -eq 0) { throw "Nenhum dispositivo Android autorizado. Conecte o celular e aceite a depuração USB." }
if ($devices.Count -eq 1) { $device = $devices[0] } else {
    Write-Host "Dispositivos:"
    for ($i = 0; $i -lt $devices.Count; $i++) { Write-Host "[$($i + 1)] $($devices[$i])" }
    $n = 0
    [void][int]::TryParse((Read-Host "Escolha o número"), [ref]$n)
    $device = $devices[$n - 1]
    if (-not $device) { throw "Escolha inválida." }
}

& $adb -s $device install -r $apk
if ($LASTEXITCODE -ne 0) { throw "A instalação falhou no dispositivo $device." }
Write-Host "APK instalado no $device." -ForegroundColor Green

# Liga a acessibilidade mantendo os serviços que já estavam ligados.
$cur = ((& $adb -s $device shell settings get secure enabled_accessibility_services) -join "").Trim()
$newVal = if ($cur -like "*$svc*") { $cur } elseif ([string]::IsNullOrWhiteSpace($cur) -or $cur -eq "null") { $svc } else { "$cur`:$svc" }
& $adb -s $device shell settings put secure enabled_accessibility_services $newVal
& $adb -s $device shell settings put secure accessibility_enabled 1
& $adb -s $device shell cmd appops set com.matheus.bot SYSTEM_ALERT_WINDOW allow 2>$null

$check = ((& $adb -s $device shell settings get secure enabled_accessibility_services) -join "").Trim()
if ($check -notlike "*$svc*") { throw "A acessibilidade não ligou no $device. Confira no celular em Configurações > Acessibilidade." }
Write-Host "Acessibilidade do Bot Sobrevivente ligada no $device." -ForegroundColor Green
