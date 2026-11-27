# 把 shared 的正式源码同步到 desktop / android 的源码树（生成物，已 gitignore）。
# 这样桌面 Maven 单模块与安卓手工 javac 都能直接编译，不需要额外 Maven 插件。
param(
    [switch]$Quiet
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$src = Join-Path $root "shared\src\main\java\com\xiangqi"
if (-not (Test-Path $src)) { throw "缺少 shared 源码: $src" }

$targets = @(
    (Join-Path $root "desktop\src\main\java\com\xiangqi"),
    (Join-Path $root "android\src\com\xiangqi")
)

foreach ($t in $targets) {
    if (Test-Path $t) { Remove-Item -Recurse -Force $t }
    $parent = Split-Path -Parent $t
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    Copy-Item -Recurse -Force $src $t
    if (-not $Quiet) { Write-Host "synced -> $t" }
}
