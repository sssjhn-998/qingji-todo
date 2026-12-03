$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'D:\android-dev\jdk-17'
$env:ANDROID_HOME = 'D:\android-dev\android-sdk'
$env:ANDROID_SDK_ROOT = 'D:\android-dev\android-sdk'
$env:GRADLE_USER_HOME = 'D:\android-dev\.gradle'
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;D:\android-dev\gradle-8.9\bin;$env:PATH"

Set-Location $PSScriptRoot
& 'D:\android-dev\gradle-8.9\bin\gradle.bat' assembleRelease --no-daemon

$versionName = '1.5.5'
$versionCode = 20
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
    releaseNotes = "1. 灵动岛全面重构：自动对齐 vivo X300 挖孔中心、32dp 精致原生比例、120Hz 无卡顿弹簧展开收起`n2. 灵动岛新增左右跟手滑动切换多条待办（支持底部页码指示点、下拉展开、上滑收起/关闭）`n3. 修复 vivo OriginOS 锁屏不显示待办清单问题：升级高优静音锁屏通道并新增一键测试与通道直达"
    apkUrl       = "http://YOUR_PC_IP:8088/$apkName"
    sha256       = $sha256
    forceUpdate  = $false
} | ConvertTo-Json -Depth 3
[System.IO.File]::WriteAllText((Join-Path $otaDir 'version.json'), $manifest, [System.Text.UTF8Encoding]::new($false))

Write-Host "打包完成：$(Resolve-Path $apkName)" -ForegroundColor Green
Write-Host "SHA-256 : $sha256" -ForegroundColor Cyan
