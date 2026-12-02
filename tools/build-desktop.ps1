# 构建桌面端：离线 Maven 测试/编译 + fat jar。
param(
    [string]$Jdk = "E:\yxxxxxzb\tools\jdk-21",
    [string]$MavenBin = "E:\yxxxxxzb\tools\maven-3.9.16\bin",
    [string]$Bash = "E:\git1\Git\bin\bash.exe",
    [string]$M2 = $env:M2,
    [switch]$Online,
    [switch]$PublicSource,
    [switch]$SkipTests,
    [switch]$NoFatJar
)

$ErrorActionPreference = "Stop"
if (-not $M2) {
    $preferred = 'D:/CodexCaches/xiangqi-studio/maven'
    $M2 = if (Test-Path -LiteralPath $preferred) { $preferred } else { Join-Path $env:USERPROFILE '.m2/repository' }
}

$root = Split-Path -Parent $PSScriptRoot
$desktop = Join-Path $root "desktop"

if (-not (Test-Path (Join-Path $Jdk "bin\java.exe"))) { throw "缺少 JDK: $Jdk" }
if (-not (Test-Path (Join-Path $MavenBin "mvn.cmd"))) { throw "缺少 Maven: $MavenBin" }

$env:JAVA_HOME = $Jdk
$env:PATH = (Join-Path $Jdk "bin") + ";" + $MavenBin + ";" + $env:PATH
$env:MAVEN_OPTS = ($env:MAVEN_OPTS + " -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Dfile.encoding=UTF-8").Trim()

& (Join-Path $PSScriptRoot "sync-shared.ps1") -Quiet

$env:M2 = $M2
$mavenArgs = @('-B', "-Dmaven.repo.local=$M2")
if ($PublicSource) { $mavenArgs += '-Ppublic-source' }
if (-not $Online) { $mavenArgs += '-o' }

Push-Location $desktop
try {
    if (-not $SkipTests) {
        Write-Host "== Maven test =="
        & mvn @mavenArgs test
        if ($LASTEXITCODE -ne 0) { throw "桌面测试失败，退出码 $LASTEXITCODE" }
    }

    Write-Host "== Maven compile =="
    & mvn @mavenArgs compile
    if ($LASTEXITCODE -ne 0) { throw "桌面编译失败，退出码 $LASTEXITCODE" }

    if (-not $NoFatJar) {
        if (-not (Test-Path $Bash)) { throw "缺少 Git Bash: $Bash" }
        Write-Host "== fat jar =="
        & $Bash "scripts/build-fat-jar.sh"
        if ($LASTEXITCODE -ne 0) { throw "fat jar 构建失败，退出码 $LASTEXITCODE" }

        $dist = Join-Path $root "dist"
        New-Item -ItemType Directory -Force -Path $dist | Out-Null
        $distJar = Join-Path $dist "xiangqi-studio-desktop.jar"
        Copy-Item -Force (Join-Path $desktop "target\app.jar") $distJar
        $visionModel = Join-Path $root 'android/assets/vision/xiangqi-board.onnx'
        if (Test-Path -LiteralPath $visionModel) {
            $modelDir = Join-Path $dist 'model'
            New-Item -ItemType Directory -Force -Path $modelDir | Out-Null
            Copy-Item -LiteralPath $visionModel -Destination (Join-Path $modelDir 'yolov11.onnx') -Force
            Copy-Item -LiteralPath (Join-Path $root 'android/assets/vision/NOTICE.md'), (Join-Path $root 'android/assets/vision/public-Xiangqi-LICENSE') -Destination $modelDir -Force
        }
        # SoundPlayer 用相对路径读 sound/*.wav，fat jar 旁边必须有这个目录。
        $soundSrc = Join-Path $desktop "src\main\resources\sound"
        if (Test-Path $soundSrc) {
            $soundDst = Join-Path $dist "sound"
            if (Test-Path $soundDst) { Remove-Item -Recurse -Force $soundDst }
            Copy-Item -Recurse -Force $soundSrc $soundDst
        }
        $hash = (Get-FileHash -Algorithm SHA256 $distJar).Hash
        Write-Host "jar : $distJar"
        Write-Host "sha256: $hash"
    }
} finally {
    Pop-Location
}

Write-Host "BUILD_OK"
exit 0
