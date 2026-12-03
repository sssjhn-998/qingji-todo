param(
    [string]$Version = "1.4.8",
    [int]$VersionCode = 13,
    [string]$Notes = "1. 彻底解决「划掉关闭 App 后锁屏不显示待办小组件」：将锁屏亮屏监听同步托管至系统级无障碍服务（划掉后台永不掉线），同时常规守护服务启用 stopWithTask=false + AlarmManager 划掉自动复活 + 启动自动恢复`n2. 灵动岛最高优先级置顶升级：开启「灵动岛最高层级置顶（覆盖挖孔）」后使用官方 TYPE_ACCESSIBILITY_OVERLAY 图层，绘制在状态栏之上并贴合包裹 vivo X300 前置镜头，点击/滑页 100% 优先响应`n3. 全新苹果 iOS 风格「一体化日期日历 + 滚轮时间选择器」：单页底部弹窗集成快捷日期胶囊、紧凑内联月历、常用时刻快选与吸附式 24 小时/分钟双滚轮，一步选完",
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$env:GIT_TERMINAL_PROMPT = '0'
$gh = "$env:LOCALAPPDATA\Programs\gh\bin\gh.exe"
if (-not (Test-Path $gh)) { $gh = "gh" }
$repo = "sssjhn-998/qingji-todo"
$tag = "v$Version"
$otaTag = "ota-v$Version"

Set-Location $PSScriptRoot
& $gh auth setup-git
$token = (& $gh auth token).Trim()
if (-not $token) { throw "未检测到 GitHub 登录态，请先执行 gh auth login" }
$authRemote = "https://x-access-token:${token}@github.com/$repo.git"

if (-not $SkipBuild) {
    & "$PSScriptRoot\build_apk.ps1"
}

$srcApk = Join-Path $PSScriptRoot "轻记待办-v$Version.apk"
if (-not (Test-Path $srcApk)) { throw "未找到 $srcApk" }
$apkName = "qingji-todo-v$Version.apk"
$sha256 = (Get-FileHash -Algorithm SHA256 $srcApk).Hash.ToLower()

# 1. 推送干净源码到 main
git add .
$staged = git diff --cached --name-only
if ($staged) {
    git commit -m "release: $tag with China multi-CDN OTA failover"
}
git push $authRemote main

# 2. 更新独立的 ota 分支（仅放 version.json 与新版 APK，支持国内 jsDelivr CDN 免代理直连）
$tmpOta = Join-Path $env:TEMP "qingji_ota_branch"
if (Test-Path $tmpOta) { Remove-Item -Recurse -Force $tmpOta }
New-Item -ItemType Directory -Force -Path $tmpOta | Out-Null

Copy-Item $srcApk (Join-Path $tmpOta $apkName) -Force
$manifest = [ordered]@{
    versionCode  = $VersionCode
    versionName  = $Version
    releaseNotes = $Notes
    apkUrl       = "https://cdn.jsdelivr.net/gh/$repo@$otaTag/$apkName"
    sha256       = $sha256
    forceUpdate  = $false
} | ConvertTo-Json -Depth 3
Set-Content -Path (Join-Path $tmpOta "version.json") -Value $manifest -Encoding UTF8

Push-Location $tmpOta
git init -b ota
git config user.name "sssjhn-998"
git config user.email "sssjhn-998@users.noreply.github.com"
git add version.json $apkName
git commit -m "ota: publish $tag ($sha256)"
git push -f $authRemote ota
git tag -f $otaTag
git push -f $authRemote $otaTag
Pop-Location
Remove-Item -Recurse -Force $tmpOta

# 3. 同步发布 GitHub Release
$uploadApk = Join-Path $PSScriptRoot "ota_release\$apkName"
Copy-Item $srcApk $uploadApk -Force
try { & $gh release delete $tag --repo $repo --yes *> $null } catch {}
& $gh release create $tag $uploadApk --repo $repo --title "轻记待办 $tag" --notes $Notes

# 4. 刷新 jsDelivr CDN 缓存
curl.exe -s "https://purge.jsdelivr.net/gh/$repo@ota/version.json" | Out-Null

Write-Host "OTA 与 GitHub Release $tag 发布完成！" -ForegroundColor Green
Write-Host "国内直连 OTA 地址：https://cdn.jsdelivr.net/gh/$repo@ota/version.json" -ForegroundColor Cyan
Write-Host "APK CDN 直链：https://cdn.jsdelivr.net/gh/$repo@$otaTag/$apkName" -ForegroundColor Cyan
