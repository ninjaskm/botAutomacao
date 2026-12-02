param(
    [Parameter(Position = 0, Mandatory = $true)]
    [ValidateSet("start", "version", "release", "report")]
    [string]$Action,

    [Parameter()]
    [string]$Serial
)

$ErrorActionPreference = "Stop"
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$apk = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"

function Find-Adb {
    $candidates = @(
        (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
        "D:\Games_D_foder\Android\Sdk\platform-tools\adb.exe",
        $(if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" })
    ) | Where-Object { $_ -and (Test-Path -LiteralPath $_) }

    if ($candidates) { return @($candidates)[0] }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "ADB não encontrado. Instale o Android SDK Platform-Tools ou configure o PATH."
}

function Find-Gradle {
    $wrapper = Join-Path $projectRoot "gradlew.bat"
    if (Test-Path -LiteralPath $wrapper) { return $wrapper }

    $cached = Join-Path $env:USERPROFILE ".gradle\wrapper\dists\gradle-8.9-bin"
    $gradle = Get-ChildItem -LiteralPath $cached -Filter "gradle.bat" -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
    if ($gradle) { return $gradle }

    $tempGradle = Join-Path $env:TEMP "gradle-8.9-dist\gradle-8.9\bin\gradle.bat"
    if (Test-Path -LiteralPath $tempGradle) { return $tempGradle }

    $cmd = Get-Command gradle -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "Gradle 8.9 não encontrado no projeto, no cache local ou no PATH."
}

function Set-Jdk21 {
    $jdk21 = @(
        (Get-ChildItem -LiteralPath "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName),
        (Get-ChildItem -LiteralPath "C:\Program Files\Java" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName),
        (Get-ChildItem -LiteralPath "C:\Program Files\Microsoft" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty FullName),
        "C:\Program Files\Android\Android Studio\jbr"
    ) | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -First 1

    if ($jdk21) {
        $env:JAVA_HOME = $jdk21
        $env:PATH = "$jdk21\bin;$env:PATH"
    }
}

function Get-ProjectVersion {
    $gradleFile = Join-Path $projectRoot "app\build.gradle.kts"
    $contents = Get-Content -LiteralPath $gradleFile -Raw
    $code = [regex]::Match($contents, 'versionCode\s*=\s*(\d+)')
    $name = [regex]::Match($contents, 'versionName\s*=\s*"([^"]+)"')
    if (-not $code.Success -or -not $name.Success) { throw "Não consegui ler versionCode/versionName em $gradleFile" }
    return [pscustomobject]@{ Code = [int]$code.Groups[1].Value; Name = $name.Groups[1].Value }
}

function Select-AndroidDevice([string]$adbPath, [string]$requestedSerial, [bool]$optional = $false) {
    $lines = & $adbPath devices
    if ($LASTEXITCODE -ne 0) {
        if ($optional) { return $null }
        throw "Não foi possível consultar os dispositivos ADB."
    }
    $available = @(
        foreach ($line in $lines) {
            if ($line -match '^([^\s]+)\s+device$' -and $Matches[1] -ne "List") { $Matches[1] }
        }
    )
    if ($requestedSerial) {
        if ($available -notcontains $requestedSerial) {
            if ($optional) { return $null }
            throw "O dispositivo '$requestedSerial' não está conectado ou autorizado no ADB."
        }
        return $requestedSerial
    }
    if ($available.Count -eq 0) {
        if ($optional) { return $null }
        throw "Nenhum dispositivo Android autorizado. Conecte o celular/emulador e aceite a depuração USB."
    }
    if ($available.Count -eq 1) { return $available[0] }

    Write-Host "Dispositivos Android conectados:"
    for ($i = 0; $i -lt $available.Count; $i++) { Write-Host "[$($i + 1)] $($available[$i])" }
    $choice = Read-Host "Escolha o número do dispositivo"
    $index = 0
    if (-not [int]::TryParse($choice, [ref]$index) -or $index -lt 1 -or $index -gt $available.Count) {
        throw "Escolha inválida."
    }
    return $available[$index - 1]
}

function Enable-BotAccessibility([string]$adbPath, [string]$deviceSerial) {
    $svc = "com.matheus.bot/com.matheus.bot.BotAccessibilityService"
    $cur = ((& $adbPath -s $deviceSerial shell settings get secure enabled_accessibility_services) -join "").Trim()
    $newVal = if ($cur -like "*$svc*") {
        $cur
    } elseif ([string]::IsNullOrWhiteSpace($cur) -or $cur -eq "null") {
        $svc
    } else {
        "$cur`:$svc"
    }
    & $adbPath -s $deviceSerial shell settings put secure enabled_accessibility_services $newVal
    & $adbPath -s $deviceSerial shell settings put secure accessibility_enabled 1
    & $adbPath -s $deviceSerial shell cmd appops set com.matheus.bot SYSTEM_ALERT_WINDOW allow 2>$null

    for ($i = 0; $i -lt 12; $i++) {
        $dump = (& $adbPath -s $deviceSerial shell dumpsys accessibility) -join "`n"
        if ($dump -match "com\.matheus\.bot/(\.BotAccessibilityService|com\.matheus\.bot\.BotAccessibilityService)") {
            break
        }
        Start-Sleep -Milliseconds 250
    }
    Write-Host "Acessibilidade do Bot Sobrevivente ativada via ADB." -ForegroundColor Cyan
}

if ($Action -eq "report") {
    $timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
    $reportDir = Join-Path $projectRoot "relatorios\relatorio_$timestamp"
    New-Item -ItemType Directory -Path $reportDir -Force | Out-Null

    $ver = Get-ProjectVersion
    Write-Host "Gerando relatório do Bot Sobrevivente v$($ver.Name)..." -ForegroundColor Cyan

    # 1. Consolida todos os arquivos .kt atuais
    $codeReport = Join-Path $reportDir "codigo_fonte_atual.txt"
    $ktFiles = Get-ChildItem -Path (Join-Path $projectRoot "app\src\main") -Recurse -Filter "*.kt" | Sort-Object FullName
    $sb = [System.Text.StringBuilder]::new()
    [void]$sb.AppendLine("=== RELATORIO DO CODIGO - BOT SOBREVIVENTE v$($ver.Name) (code $($ver.Code)) ===")
    [void]$sb.AppendLine("Gerado em: $(Get-Date -Format 'dd/MM/yyyy HH:mm:ss')`n")
    foreach ($f in $ktFiles) {
        $rel = $f.FullName.Substring($projectRoot.Length + 1)
        [void]$sb.AppendLine("// ========================================================")
        [void]$sb.AppendLine("// ARQUIVO: $rel")
        [void]$sb.AppendLine("// ========================================================")
        [void]$sb.AppendLine([System.IO.File]::ReadAllText($f.FullName, [System.Text.UTF8Encoding]::new($false)))
        [void]$sb.AppendLine("")
    }
    [System.IO.File]::WriteAllText($codeReport, $sb.ToString(), [System.Text.UTF8Encoding]::new($false))
    Write-Host "[OK] Código consolidado ($($ktFiles.Count) arquivos) -> $codeReport" -ForegroundColor Green

    # 2. Se houver dispositivo Android conectado, puxa logs e arquivos salvos pelo app
    try {
        $adb = Find-Adb
        $device = Select-AndroidDevice $adb $Serial $true
        if ($device) {
            $logFile = Join-Path $reportDir "android_logcat.txt"
            & $adb -s $device logcat -d -v time | Select-String -Pattern "com\.matheus\.bot|BotAccessibility|Brain|ScreenCapture|FloatingOverlay|AndroidRuntime" | Out-File -FilePath $logFile -Encoding utf8
            Write-Host "[OK] Logs do Android ($device) -> $logFile" -ForegroundColor Green

            $appFilesDir = Join-Path $reportDir "android_files"
            & $adb -s $device pull "/sdcard/Android/data/com.matheus.bot/files" $appFilesDir 2>$null | Out-Null
            if (Test-Path $appFilesDir) {
                Write-Host "[OK] Arquivos/gravações do app puxados -> $appFilesDir" -ForegroundColor Green
            }
        } else {
            Write-Host "[INFO] Nenhum dispositivo ADB conectado; gerado apenas o relatório do projeto local." -ForegroundColor Yellow
        }
    } catch {
        Write-Host "[WARN] Não foi possível coletar dados via ADB: $($_.Exception.Message)" -ForegroundColor Yellow
    }

    Write-Host "`nRelatório concluído em: $reportDir" -ForegroundColor Cyan
    return
}

if ($Action -eq "version") {
    $projectVersion = Get-ProjectVersion
    Write-Host "Versão do projeto: v$($projectVersion.Name) (code $($projectVersion.Code))"
    $adb = Find-Adb
    $device = Select-AndroidDevice $adb $Serial
    $packageInfo = @(& $adb -s $device shell dumpsys package com.matheus.bot)
    if ($LASTEXITCODE -ne 0) { throw "Não consegui ler a versão instalada em $device." }
    $nameLine = $packageInfo | Select-String -Pattern 'versionName=' | Select-Object -First 1
    $codeLine = $packageInfo | Select-String -Pattern 'versionCode=' | Select-Object -First 1
    $installedName = if ($nameLine) { [regex]::Match($nameLine.ToString(), 'versionName=([^\s]+)').Groups[1].Value } else { "não instalado" }
    $installedCode = if ($codeLine) { [regex]::Match($codeLine.ToString(), 'versionCode=(\d+)').Groups[1].Value } else { "?" }
    Write-Host "Versão no Android ($device): v$installedName (code $installedCode)"
    if ($installedName -eq $projectVersion.Name -and $installedCode -eq [string]$projectVersion.Code) {
        Write-Host "Projeto e Android estão na mesma versão." -ForegroundColor Green
    } else {
        Write-Host "O APK instalado não corresponde à versão atual do projeto." -ForegroundColor Yellow
    }
    return
}

$gradle = Find-Gradle

if ($Action -eq "release") {
    $gradleFile = Join-Path $projectRoot "app\build.gradle.kts"
    $original = Get-Content -LiteralPath $gradleFile -Raw
    $current = Get-ProjectVersion
    $newName = ([decimal]::Parse($current.Name, [Globalization.CultureInfo]::InvariantCulture) + [decimal]0.001).ToString("0.000", [Globalization.CultureInfo]::InvariantCulture)
    $newCode = $current.Code + 1
    $codeRegex = [regex]::new('versionCode\s*=\s*\d+')
    $nameRegex = [regex]::new('versionName\s*=\s*"[^"]+"')
    $updated = $codeRegex.Replace($original, "versionCode = $newCode", 1)
    $updated = $nameRegex.Replace($updated, "versionName = `"$newName`"", 1)
    [System.IO.File]::WriteAllText($gradleFile, $updated, [System.Text.UTF8Encoding]::new($false))
    Set-Jdk21
    Write-Host "Finalizando versão v$newName (code $newCode)..."
    Push-Location $projectRoot
    try { & $gradle assembleDebug; $buildExit = $LASTEXITCODE } finally { Pop-Location }
    if ($buildExit -ne 0) {
        [System.IO.File]::WriteAllText($gradleFile, $original, [System.Text.UTF8Encoding]::new($false))
        throw "Build falhou; restaurei a versão anterior $($current.Name)."
    }
    $apk = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"
    $releaseApk = Join-Path (Join-Path $env:USERPROFILE "Downloads") "BotSobrevivente-v$newName-debug.apk"
    Copy-Item -LiteralPath $apk -Destination $releaseApk -Force
    Write-Host "Versão v$newName gerada e salva em $releaseApk" -ForegroundColor Green
    return
}

$adb = Find-Adb
$device = Select-AndroidDevice $adb $Serial
Set-Jdk21

Write-Host "Compilando o app..."
Push-Location $projectRoot
try { & $gradle assembleDebug } finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw "A compilação falhou; o app não foi instalado." }
if (-not (Test-Path -LiteralPath $apk)) { throw "APK de depuração não foi gerado: $apk" }

Write-Host "Instalando no dispositivo $device..."
& $adb -s $device install -r $apk
if ($LASTEXITCODE -ne 0) { throw "A instalação falhou no dispositivo $device." }
Write-Host "Instalacao concluida com sucesso! ($device)" -ForegroundColor Green

Enable-BotAccessibility $adb $device

Write-Host "Abrindo o Bot Sobrevivente..."
& $adb -s $device shell monkey -p com.matheus.bot 1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw "O app foi instalado, mas não consegui abri-lo." }
Write-Host "Pronto. Toque em Iniciar Painel Flutuante no app e confirme a captura de tela do Android."
