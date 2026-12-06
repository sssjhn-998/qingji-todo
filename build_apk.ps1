$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME -or -not (Test-Path $env:JAVA_HOME)) {
    if (Test-Path 'D:\android-dev\jdk-17') { $env:JAVA_HOME = 'D:\android-dev\jdk-17' }
}
if (-not $env:ANDROID_HOME -or -not (Test-Path "$env:ANDROID_HOME\platforms\android-35")) {
    if (Test-Path "$env:LOCALAPPDATA\Android\Sdk\platforms\android-35") {
        $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
    } elseif (Test-Path 'D:\android-dev\android-sdk\platforms\android-35') {
        $env:ANDROID_HOME = 'D:\android-dev\android-sdk'
    } elseif (Test-Path "$env:LOCALAPPDATA\Android\Sdk") {
        $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
    } elseif (Test-Path 'D:\android-dev\android-sdk') {
        $env:ANDROID_HOME = 'D:\android-dev\android-sdk'
    }
}
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:PATH"

Set-Location $PSScriptRoot
& "$PSScriptRoot\gradlew.bat" assembleRelease --no-daemon

$versionName = '1.5.12'
$versionCode = 27
$apkName = "轻记待办-v$versionName.apk"
Copy-Item 'app\build\outputs\apk\release\app-release.apk' $apkName -Force

$otaDir = Join-Path $PSScriptRoot 'ota_release'
New-Item -ItemType Directory -Force -Path $otaDir | Out-Null
Get-ChildItem $otaDir -Filter '*.apk' | Remove-Item -Force -ErrorAction SilentlyContinue
$otaApk = Join-Path $otaDir $apkName
Copy-Item $apkName $otaApk -Force
$sha256 = (Get-FileHash -Algorithm SHA256 $otaApk).Hash.ToLower()

$manifest = [ordered]@{
    versionCode  = $versionCode
    versionName  = $versionName
    releaseNotes = "1. 新增系统日历同步：支持新建默认同步、单条开关与一键批量同步，完整联动增删改/顺延/完成及重复周期（适配 vivo OriginOS 系统日历）`n2. 新增系统闹钟快捷添加：编辑定时待办时可一键写入系统时钟响铃（自动带入标题与重复星期，静默失败自动降级确认页）`n3. 彻底修复「一句话智能识别」：全面支持中文与阿拉伯数字混写、修复「X点半」识别异常，新建待办保存时默认自动应用识别结果（支持预览与一键忽略）"
    apkUrl       = "http://YOUR_PC_IP:8088/$apkName"
    sha256       = $sha256
    forceUpdate  = $false
} | ConvertTo-Json -Depth 3
[System.IO.File]::WriteAllText((Join-Path $otaDir 'version.json'), $manifest, [System.Text.UTF8Encoding]::new($false))

Write-Host "打包完成：$(Resolve-Path $apkName)" -ForegroundColor Green
Write-Host "SHA-256 : $sha256" -ForegroundColor Cyan
