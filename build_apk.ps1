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
if ($LASTEXITCODE -ne 0) {
    throw "Gradle assembleRelease 构建失败 (exit=$LASTEXITCODE)"
}

$versionName = '1.5.13'
$versionCode = 28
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
    releaseNotes = "1. 修复 vivo OriginOS 系统日历写入失败问题：重构单次/重复日程 DTEND 与 DURATION 字段兼容性，新增多账户回退、自动创建本地兜底日历、设置页目标日历切换及实时写入结果提示`n2. 新增首页「日期索引条」（全部 / 今日 / 明日 / 后天 + 7 天带圆点轨道），选中单日按上午/下午/晚上查看，全部与计划视图改为严格按日期分组，彻底告别不同天下午混在一起`n3. 新增可随时拉出的「全月日程日历」界面：支持跨月浏览、日程状态圆点、切换当天/本月全部日程，并支持直接勾选、编辑与按指定日期新建提醒"
    apkUrl       = "http://YOUR_PC_IP:8088/$apkName"
    sha256       = $sha256
    forceUpdate  = $false
} | ConvertTo-Json -Depth 3
[System.IO.File]::WriteAllText((Join-Path $otaDir 'version.json'), $manifest, [System.Text.UTF8Encoding]::new($false))

Write-Host "打包完成：$(Resolve-Path $apkName)" -ForegroundColor Green
Write-Host "SHA-256 : $sha256" -ForegroundColor Cyan
