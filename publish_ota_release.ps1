param(
    [string]$Version = "1.4.9",
    [int]$VersionCode = 14,
    [string]$Notes = "1. 彻底根治「灵动岛缩小后出现左右滑动/跳动」：摒弃单窗口动态改宽，升级为「恒定宽紧凑窗 + 恒定宽展开窗」同坐标像素级交接并关闭系统窗口动画（windowAnimations=0），收起改用临界阻尼、紧凑态宽度永久恒定且切页改为纯净淡入淡出`n2. 包含 v1.4.8 全部能力：无障碍顶层置顶覆盖挖孔 + 划掉后台锁屏小组件永不掉线 + 苹果风一体化日历与滚轮时间选择器",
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
