$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not (Test-Path ".\school.json")) {
    Write-Error "未找到根目录 school.json，请先创建或恢复该文件。"
}

$cfg = Get-Content ".\school.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$rawId = ($cfg.id -as [string]).Trim().ToLower() -replace "[^a-z0-9]", ""
$schoolId = if ([string]::IsNullOrWhiteSpace($rawId)) { "universal" } elseif ($rawId[0] -notmatch "[a-z]") { "s$rawId" } else { $rawId }
$appName = if ([string]::IsNullOrWhiteSpace($cfg.appName)) { "brave课表通用版" } else { $cfg.appName.Trim() }

Write-Host "=== 正在为 [$($cfg.schoolName)] 构建专属 APK ($appName / com.brave.timetable.$schoolId) ===" -ForegroundColor Cyan

# 自动探测常见本机 JDK / SDK 路径
if (-not $env:JAVA_HOME) {
    foreach ($candidate in @("E:\toolchain\jdk21", "C:\Program Files\Java\jdk-21", "C:\Program Files\Eclipse Adoptium\jdk-21*")) {
        $found = Get-Item $candidate -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($found) { $env:JAVA_HOME = $found.FullName; break }
    }
}
if (-not $env:ANDROID_HOME) {
    foreach ($candidate in @("E:\toolchain\android-sdk", "$env:LOCALAPPDATA\Android\Sdk")) {
        if (Test-Path $candidate) { $env:ANDROID_HOME = $candidate; break }
    }
}

if (-not $env:JAVA_HOME -or -not $env:ANDROID_HOME) {
    Write-Host ""
    Write-Host "未检测到本机 JDK 21 或 Android SDK！" -ForegroundColor Yellow
    Write-Host "无需折腾本地环境：请直接把改好的 school.json 推送到你的 GitHub Fork 仓库，" -ForegroundColor Yellow
    Write-Host "GitHub Actions 云端会在 3~5 分钟内免费自动编译好专属 APK 供下载！" -ForegroundColor Green
    exit 1
}

$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
if (-not $env:GRADLE_USER_HOME -and (Test-Path "E:\toolchain\gradle-home")) {
    $env:GRADLE_USER_HOME = "E:\toolchain\gradle-home"
}

$gradleCmd = if (Test-Path "E:\toolchain\gradle-9.8.1\bin\gradle.bat") {
    "E:\toolchain\gradle-9.8.1\bin\gradle.bat"
} else {
    ".\gradlew.bat"
}

& $gradleCmd :androidApp:assembleDebug --no-daemon

$apk = Get-ChildItem ".\androidApp\build\outputs\apk\debug" -Filter "*$schoolId*arm64-v8a*.apk" |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $apk) {
    $apk = Get-ChildItem ".\androidApp\build\outputs\apk\debug" -Filter "*arm64-v8a*.apk" |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
}
if ($apk) {
    $outPath = Join-Path $PSScriptRoot "brave-timetable-$schoolId-arm64.apk"
    Copy-Item $apk.FullName $outPath -Force
    Write-Host "=== 构建成功！专属安装包已生成：$outPath ===" -ForegroundColor Green
} else {
    Write-Error "编译结束但未找到 arm64-v8a APK 输出。"
}
