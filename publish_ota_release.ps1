param(
    [string]$Tag = "v1.4.2",
    [string]$Notes = "内置默认 GitHub Releases OTA 更新源，开箱即享自动升级推送。"
)

$ErrorActionPreference = 'Stop'
$gh = "$env:LOCALAPPDATA\Programs\gh\bin\gh.exe"
if (-not (Test-Path $gh)) { $gh = "gh" }

Set-Location $PSScriptRoot
& "$PSScriptRoot\build_apk.ps1"

$ver = $Tag.TrimStart('v', 'V')
$apkPath = Join-Path $PSScriptRoot "轻记待办-v$ver.apk"
if (-not (Test-Path $apkPath)) {
    throw "未找到打包输出：$apkPath"
}

& $gh release create $Tag $apkPath --repo "sssjhn-998/qingji-todo" --title "轻记待办 $Tag" --notes $Notes
Write-Host "GitHub Release $Tag 发布成功！" -ForegroundColor Green
