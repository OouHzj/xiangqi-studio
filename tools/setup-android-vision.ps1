#requires -Version 7.0
param([string]$ModelFile, [string]$AarFile)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$android = Join-Path $root 'android'
$cache = Join-Path $root 'build/vision-cache'
New-Item -ItemType Directory -Force -Path $cache | Out-Null

function Get-VerifiedInput($localFile, $name, $url, $hash) {
    if ($localFile) {
        $file = (Resolve-Path -LiteralPath $localFile).Path
    } else {
        $file = Join-Path $cache $name
        if (!(Test-Path -LiteralPath $file) -or (Get-FileHash -LiteralPath $file).Hash -ne $hash) {
            $tempFile = Join-Path $cache ([guid]::NewGuid().ToString() + '.part')
            try {
                Invoke-WebRequest -Uri $url -OutFile $tempFile
                if ((Get-FileHash -LiteralPath $tempFile).Hash -ne $hash) { throw "$name SHA-256 不匹配" }
                [IO.File]::Move($tempFile, $file, $true)
            } finally {
                if (Test-Path -LiteralPath $tempFile) { Remove-Item -LiteralPath $tempFile }
            }
        }
    }
    if ((Get-FileHash -LiteralPath $file).Hash -ne $hash) { throw "$name SHA-256 不匹配" }
    return $file
}

$model = Get-VerifiedInput $ModelFile 'yolov11.onnx' 'https://raw.githubusercontent.com/sojourners/public-Xiangqi/2d41525095639548059ebd930b0af4d29efc1364/src/main/resources/model/yolov11.onnx' '099C4EF0CBFBD07F680037BB1AABF59024F5C0243964B36AEEC7C7A57F7213E1'
$aar = Get-VerifiedInput $AarFile 'onnxruntime-android-1.19.2.aar' 'https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.19.2/onnxruntime-android-1.19.2.aar' '84737DD1FDB715F0EE695C0A9864F6949B66ECB4C46CA733BC9211BF0C2A7B5F'

$entries = @{
    'classes.jar' = 'deps/onnxruntime-android-1.19.2.jar'
    'jni/arm64-v8a/libonnxruntime.so' = 'libs/arm64-v8a/libonnxruntime.so'
    'jni/arm64-v8a/libonnxruntime4j_jni.so' = 'libs/arm64-v8a/libonnxruntime4j_jni.so'
}
$archive = [IO.Compression.ZipFile]::OpenRead($aar)
try {
    foreach ($name in $entries.Keys) {
        $dest = Join-Path $android $entries[$name]
        [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest)) | Out-Null
        [IO.Compression.ZipFileExtensions]::ExtractToFile($archive.GetEntry($name), $dest, $true)
    }
} finally {
    $archive.Dispose()
}
$target = Join-Path $android 'assets/vision/xiangqi-board.onnx'
if ($model -ne $target) { Copy-Item -LiteralPath $model -Destination $target -Force }
Write-Host 'Android 连线模型和 ARM64 推理库已就绪'
