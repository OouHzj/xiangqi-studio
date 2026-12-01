# 构建安卓 APK：aapt2 -> javac -> d8 -> package -> zipalign -> apksigner
# 不依赖 Gradle / Android Studio。默认使用本机已验证的工具链。
param(
    [string]$Sdk = "E:\tools\android-sdk",
    [string]$Jdk = "E:\PYCHARM CWJ\PyCharm 2025.1.6.1\jbr",
    [string]$Python = "E:\PYTHON CWJ\python.exe",
    [string]$Version = "",      # 省略=自动用 AndroidManifest.xml 里的 versionName
    [switch]$NoSign
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$android = Join-Path $root "android"
$out = Join-Path $android "out"
$gen = Join-Path $android "gen"
$classes = Join-Path $out "classes"
$dexDir = Join-Path $out "dex"
$buildTools = Join-Path $Sdk "build-tools\37.0.0"
$androidJar = Join-Path $Sdk "platforms\android-37.0\android.jar"
$aapt2 = Join-Path $buildTools "aapt2.exe"
$zipalign = Join-Path $buildTools "zipalign.exe"
$d8Jar = Join-Path $buildTools "lib\d8.jar"
$apksignerJar = Join-Path $buildTools "lib\apksigner.jar"
$java = Join-Path $Jdk "bin\java.exe"
$javac = Join-Path $Jdk "bin\javac.exe"
$packagePy = Join-Path $PSScriptRoot "package_apk.py"
$keystore = Join-Path $android "hsh.keystore"
$ksAlias = "hsh"
$ortJar = Join-Path $android "deps/onnxruntime-android-1.19.2.jar"
$classpath = "$androidJar;$ortJar"

foreach ($p in @($aapt2, $zipalign, $androidJar, $d8Jar, $apksignerJar, $java, $javac, $Python, $packagePy, $ortJar)) {
    if (-not (Test-Path -LiteralPath $p)) { throw "缺少构建工具: $p" }
}

foreach ($relative in 'assets/vision/xiangqi-board.onnx',
        'libs/arm64-v8a/libonnxruntime.so', 'libs/arm64-v8a/libonnxruntime4j_jni.so') {
    $file = Join-Path $android $relative
    if (-not (Test-Path -LiteralPath $file -PathType Leaf) -or (Get-Item -LiteralPath $file).Length -eq 0) {
        throw "连线识别模型或运行库缺失: $file"
    }
}

foreach ($name in 'standard.book', 'trained.book') {
    $asset = Join-Path $android "assets/book/$name"
    if (-not (Test-Path -LiteralPath $asset -PathType Leaf) -or (Get-Item -LiteralPath $asset).Length -eq 0) {
        throw "内置开局库缺失或为空: $asset"
    }
}

function Invoke-Checked {
    param([string]$Exe, [string[]]$Arguments, [string]$Label)
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Label 失败，退出码 $LASTEXITCODE" }
}

& (Join-Path $PSScriptRoot "sync-shared.ps1") -Quiet

# -Version 只改产物文件名，真正的版本号写在 AndroidManifest.xml 里。
# 两边一旦不同步，就会出现"装着 2.9 的包、系统里显示 2.8"这种脏账（上一轮真踩过），
# 所以这里硬校验：文件名版本 ≠ 清单版本 直接停。
$manifestPath = Join-Path $android "AndroidManifest.xml"
$manifestText = Get-Content -LiteralPath $manifestPath -Raw
$mVer = [regex]::Match($manifestText, 'android:versionName="([^"]+)"')
$mCode = [regex]::Match($manifestText, 'android:versionCode="(\d+)"')
if (-not $mVer.Success -or -not $mCode.Success) { throw "AndroidManifest.xml 里找不到 versionName/versionCode" }
if ($Version -eq "") { $Version = $mVer.Groups[1].Value }   # 没传就用清单里的，不用记两个地方
if ($mVer.Groups[1].Value -ne $Version) {
    throw "版本不同步：-Version $Version，但 AndroidManifest.xml 是 $($mVer.Groups[1].Value)（versionCode $($mCode.Groups[1].Value)）"
}
Write-Host "== 版本 $Version / vc$($mCode.Groups[1].Value) =="

Write-Host "== 清理 out/gen =="
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
if (Test-Path $gen) { Remove-Item -Recurse -Force $gen }
New-Item -ItemType Directory -Force -Path $out, $gen, $classes, $dexDir | Out-Null

Write-Host "== aapt2 compile =="
Invoke-Checked $aapt2 @("compile", "--dir", (Join-Path $android "res"), "-o", (Join-Path $out "res.zip")) "aapt2 compile"

Write-Host "== aapt2 link =="
Invoke-Checked $aapt2 @(
    "link", "-o", (Join-Path $out "base.apk"),
    "-I", $androidJar,
    "--manifest", (Join-Path $android "AndroidManifest.xml"),
    "--java", $gen,
    (Join-Path $out "res.zip")
) "aapt2 link"

Write-Host "== javac =="
$javaFiles = @()
$javaFiles += Get-ChildItem -Path (Join-Path $android "src"), $gen -Recurse -Filter *.java -File |
    ForEach-Object { $_.FullName }
if ($javaFiles.Count -eq 0) { throw "没有找到 Java 源文件" }
$javacArgs = @(
    "-J-Duser.language=en", "-encoding", "UTF-8",
    "-source", "11", "-target", "11",
    "-classpath", $classpath,
    "-d", $classes
) + $javaFiles
Invoke-Checked $javac $javacArgs "javac"

Write-Host "== d8 =="
$classFiles = @(Get-ChildItem -Path $classes -Recurse -Filter *.class -File | ForEach-Object { $_.FullName })
if ($classFiles.Count -eq 0) { throw "没有找到 class 文件" }
$d8Args = @("-cp", $d8Jar, "com.android.tools.r8.D8", "--release", "--min-api", "24",
    "--lib", $androidJar, "--output", $dexDir, $ortJar) + $classFiles
Invoke-Checked $java $d8Args "d8"

Write-Host "== package =="
$unsigned = Join-Path $out "unsigned.apk"
$libDir = Join-Path $android "libs"
$pkgArgs = @($packagePy, (Join-Path $out "base.apk"), $dexDir, (Join-Path $android "assets"), $unsigned)
if (Test-Path $libDir) { $pkgArgs += $libDir }
Invoke-Checked $Python $pkgArgs "package"

Write-Host "== zipalign =="
$aligned = Join-Path $out "aligned.apk"
Invoke-Checked $zipalign @("-f", "-p", "4", $unsigned, $aligned) "zipalign"

if ($NoSign) {
    $final = $aligned
} else {
    Write-Host "== apksigner =="
    $final = Join-Path $out "xiangqi-studio-$Version.apk"
    if (Test-Path $final) { Remove-Item -Force $final }
    $originalPassword = $env:XQ_ANDROID_SIGNING_PASSWORD
    try {
        if (-not $env:XQ_ANDROID_SIGNING_PASSWORD) {
            $credential = Join-Path $env:LOCALAPPDATA 'XiangqiStudio/android-signing.clixml'
            if (-not (Test-Path -LiteralPath $credential)) {
                throw '请设置 XQ_ANDROID_SIGNING_PASSWORD，或配置本机签名凭据。'
            }
            $secure = Import-Clixml -LiteralPath $credential
            if ($secure -isnot [securestring]) { throw '签名凭据格式无效' }
            $env:XQ_ANDROID_SIGNING_PASSWORD = ConvertFrom-SecureString -SecureString $secure -AsPlainText
        }
        Invoke-Checked $java @(
            "-jar", $apksignerJar, "sign",
            "--ks", $keystore,
            "--ks-pass", "env:XQ_ANDROID_SIGNING_PASSWORD",
            "--key-pass", "env:XQ_ANDROID_SIGNING_PASSWORD",
            "--ks-key-alias", $ksAlias,
            "--out", $final,
            $aligned
        ) "apksigner"
    } finally {
        $env:XQ_ANDROID_SIGNING_PASSWORD = $originalPassword
    }
}

$dist = Join-Path $root "dist"
New-Item -ItemType Directory -Force -Path $dist | Out-Null
$distApk = Join-Path $dist ("xiangqi-studio-android-$Version.apk")
Copy-Item -Force $final $distApk
$hash = (Get-FileHash -Algorithm SHA256 $distApk).Hash
Write-Host ""
Write-Host "BUILD_OK"
Write-Host "apk : $distApk"
Write-Host "sha256: $hash"
exit 0
