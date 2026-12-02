#requires -Version 7.0
param(
    [string]$Jdk = 'E:/yxxxxxzb/tools/jdk-21',
    [string]$Dist = (Join-Path (Split-Path -Parent $PSScriptRoot) 'dist'),
    [string]$Output = (Join-Path (Split-Path -Parent $PSScriptRoot) 'dist/windows'),
    [string]$Version = '3.5.1'
)
$ErrorActionPreference = 'Stop'
$packager = Join-Path $Jdk 'bin/jpackage.exe'
$jarName = 'xiangqi-studio-desktop.jar'
foreach ($required in $packager, (Join-Path $Dist $jarName)) {
    if (!(Test-Path -LiteralPath $required -PathType Leaf)) { throw "缺少 $required" }
}
[IO.Directory]::CreateDirectory($Output) | Out-Null
if (Test-Path -LiteralPath (Join-Path $Output 'XiangqiStudio')) { throw '输出目录已含 XiangqiStudio，请选择新的 -Output 目录' }
$inputDir = Join-Path $Output ('.package-' + [guid]::NewGuid())
[IO.Directory]::CreateDirectory($inputDir) | Out-Null
try {
    Copy-Item -LiteralPath (Join-Path $Dist $jarName) -Destination $inputDir
    Copy-Item -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) 'desktop/LICENSE') -Destination $inputDir
    foreach ($name in 'model','sound') {
        $asset = Join-Path $Dist $name
        if (Test-Path -LiteralPath $asset) { Copy-Item -Recurse -LiteralPath $asset -Destination $inputDir }
    }
    & $packager --type app-image --name XiangqiStudio --app-version $Version --dest $Output --input $inputDir --main-jar $jarName --main-class com.sojourners.chess.Main --add-modules 'java.se,jdk.unsupported,jdk.charsets,jdk.crypto.ec,jdk.zipfs' --jlink-options '--strip-debug --no-man-pages --no-header-files'
    if ($LASTEXITCODE -ne 0) { throw "jpackage 退出码 $LASTEXITCODE" }
    $app = Join-Path $Output 'XiangqiStudio'
    if (!(Test-Path -LiteralPath (Join-Path $app 'runtime/bin/java.exe'))) { throw '运行包缺少内置引擎需要的 java.exe' }
    Get-Item -LiteralPath (Join-Path $app 'XiangqiStudio.exe') | Select-Object -ExpandProperty FullName
    Copy-Item -LiteralPath (Join-Path (Split-Path -Parent $PSScriptRoot) 'desktop/QUICKSTART.md') -Destination (Join-Path $app '使用说明.md')
} finally {
    $parent = (Resolve-Path -LiteralPath $Output).Path
    $tmp = Get-Item -LiteralPath $inputDir
    if ($tmp.Parent.FullName -eq $parent -and $tmp.Name -match '^\.package-[0-9a-f-]{36}$' -and !($tmp.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        Remove-Item -LiteralPath $tmp.FullName -Force -Recurse
    }
}
