param(
    [switch]$NoAutoSetup
)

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

$toolchainRoot = Join-Path $PSScriptRoot ".toolchain"
$portableJdkDir = Join-Path $toolchainRoot "jdk21"
$portableSdkDir = Join-Path $toolchainRoot "android-sdk"

# 1. 自动探测常见本机 JDK 21 路径
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
    $env:JAVA_HOME = $null
    $jdkCandidates = @(
        $portableJdkDir,
        "E:\toolchain\jdk21",
        "C:\Program Files\Eclipse Adoptium\jdk-21*",
        "C:\Program Files\Java\jdk-21*",
        "C:\Program Files\Microsoft\jdk-21*",
        "$env:USERPROFILE\.jdks\*21*"
    )
    foreach ($pattern in $jdkCandidates) {
        $found = Get-Item $pattern -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
        if ($found -and (Test-Path (Join-Path $found.FullName "bin\java.exe"))) {
            $env:JAVA_HOME = $found.FullName
            break
        }
    }
}

# 2. 若未找到 JDK 21，自动下载免安装绿色版 Eclipse Temurin JDK 21 到 .toolchain/jdk21
if (-not $env:JAVA_HOME) {
    if ($NoAutoSetup) {
        Write-Error "未检测到本机 JDK 21（已指定 -NoAutoSetup）。请安装 JDK 21 或去掉 -NoAutoSetup 让脚本自动配置。"
    }
    Write-Host "[自动配环境 1/2] 未检测到 JDK 21，正在下载绿色版 JDK 21 到 .toolchain\jdk21 ..." -ForegroundColor Yellow
    New-Item -ItemType Directory -Path $toolchainRoot -Force | Out-Null
    $jdkZip = Join-Path $toolchainRoot "temurin-jdk21.zip"
    $jdkExtract = Join-Path $toolchainRoot "jdk21_extract"
    $jdkUrl = "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse"
    Invoke-WebRequest -Uri $jdkUrl -OutFile $jdkZip -UseBasicParsing
    if (Test-Path $jdkExtract) { Remove-Item $jdkExtract -Recurse -Force }
    Expand-Archive -Path $jdkZip -DestinationPath $jdkExtract -Force
    $innerJdk = Get-ChildItem $jdkExtract -Directory | Select-Object -First 1
    if (-not $innerJdk) { Write-Error "解压 JDK 21 失败，请检查网络连接后重试。" }
    if (Test-Path $portableJdkDir) { Remove-Item $portableJdkDir -Recurse -Force }
    Move-Item $innerJdk.FullName $portableJdkDir
    Remove-Item $jdkExtract -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item $jdkZip -Force -ErrorAction SilentlyContinue
    $env:JAVA_HOME = $portableJdkDir
    Write-Host "JDK 21 就绪：$env:JAVA_HOME" -ForegroundColor Green
}

$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

# 3. 自动探测常见本机 Android SDK 路径
if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    $env:ANDROID_HOME = $null
    foreach ($candidate in @($portableSdkDir, "E:\toolchain\android-sdk", "$env:LOCALAPPDATA\Android\Sdk", "$env:ANDROID_SDK_ROOT")) {
        if ($candidate -and (Test-Path $candidate)) {
            $env:ANDROID_HOME = $candidate
            break
        }
    }
}

# 4. 若未找到 Android SDK，自动下载绿色版 Command-Line Tools 到 .toolchain/android-sdk
if (-not $env:ANDROID_HOME) {
    if ($NoAutoSetup) {
        Write-Error "未检测到本机 Android SDK（已指定 -NoAutoSetup）。请安装 Android SDK 或去掉 -NoAutoSetup 让脚本自动配置。"
    }
    Write-Host "[自动配环境 2/2] 未检测到 Android SDK，正在下载精简版 Android SDK 到 .toolchain\android-sdk ..." -ForegroundColor Yellow
    New-Item -ItemType Directory -Path $portableSdkDir -Force | Out-Null
    $cmdZip = Join-Path $toolchainRoot "cmdline-tools.zip"
    $cmdExtract = Join-Path $toolchainRoot "cmdline_extract"
    $cmdUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
    Invoke-WebRequest -Uri $cmdUrl -OutFile $cmdZip -UseBasicParsing
    if (Test-Path $cmdExtract) { Remove-Item $cmdExtract -Recurse -Force }
    Expand-Archive -Path $cmdZip -DestinationPath $cmdExtract -Force
    $latestDir = Join-Path $portableSdkDir "cmdline-tools\latest"
    New-Item -ItemType Directory -Path (Split-Path $latestDir -Parent) -Force | Out-Null
    if (Test-Path $latestDir) { Remove-Item $latestDir -Recurse -Force }
    Move-Item (Join-Path $cmdExtract "cmdline-tools") $latestDir
    Remove-Item $cmdExtract -Recurse -Force -ErrorAction SilentlyContinue
    Remove-Item $cmdZip -Force -ErrorAction SilentlyContinue
    $env:ANDROID_HOME = $portableSdkDir
}

$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

# 5. 确保已安装 android-37.0 / android-37 平台（首次本地打包自动拉取）
$hasPlatform37 = (Test-Path (Join-Path $env:ANDROID_HOME "platforms\android-37.0")) -or (Test-Path (Join-Path $env:ANDROID_HOME "platforms\android-37"))
if (-not $hasPlatform37) {
    $sdkm = Join-Path $env:ANDROID_HOME "cmdline-tools\latest\bin\sdkmanager.bat"
    if (Test-Path $sdkm) {
        Write-Host "正在自动安装 Android 编译平台（首次需要 1~3 分钟）..." -ForegroundColor Yellow
        $yesInput = ("y`n" * 30)
        $yesInput | & $sdkm --sdk_root="$env:ANDROID_HOME" --licenses | Out-Null
        & $sdkm --sdk_root="$env:ANDROID_HOME" "platform-tools" "platforms;android-37.0"
        if ($LASTEXITCODE -ne 0) {
            & $sdkm --sdk_root="$env:ANDROID_HOME" "platform-tools" "platforms;android-37"
        }
    }
}

# 写入 local.properties 确保 Gradle 准确找到 SDK
$escapedSdk = $env:ANDROID_HOME.Replace("\", "\\").Replace(":", "\:")
Set-Content -Path (Join-Path $PSScriptRoot "local.properties") -Value "sdk.dir=$escapedSdk" -Encoding ASCII

if (-not $env:GRADLE_USER_HOME -and (Test-Path "E:\toolchain\gradle-home")) {
    $env:GRADLE_USER_HOME = "E:\toolchain\gradle-home"
}

$gradleCmd = if (Test-Path "E:\toolchain\gradle-9.8.1\bin\gradle.bat") {
    "E:\toolchain\gradle-9.8.1\bin\gradle.bat"
} else {
    ".\gradlew.bat"
}

Write-Host "正在编译 [$($cfg.schoolName)] 专属安卓安装包（首次下载依赖约 3~8 分钟，后续仅需 1 分钟）..." -ForegroundColor Cyan
& $gradleCmd :androidApp:assembleDebug --no-daemon
if ($LASTEXITCODE -ne 0) {
    Write-Error "Gradle 编译失败（退出码 $LASTEXITCODE），请检查上方报错信息。"
}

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
