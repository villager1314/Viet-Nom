$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$download = Join-Path $root '.downloads'
New-Item -ItemType Directory -Force $download | Out-Null

$modelArchive = Join-Path $download 'vits-piper-vi_VN-vais1000-medium.tar.bz2'
if (!(Test-Path $modelArchive)) {
  Invoke-WebRequest 'https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-vi_VN-vais1000-medium.tar.bz2' -OutFile $modelArchive
}
tar -xf $modelArchive -C $download
$model = Join-Path $download 'vits-piper-vi_VN-vais1000-medium'
Copy-Item $model (Join-Path $root 'android/app/src/main/assets') -Recurse -Force
Copy-Item $model (Join-Path $root 'windows/assets') -Recurse -Force

$aar = Join-Path $root 'android/app/libs/sherpa-onnx-1.13.4.aar'
New-Item -ItemType Directory -Force (Split-Path $aar) | Out-Null
if (!(Test-Path $aar)) {
  Invoke-WebRequest 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.4/sherpa-onnx-1.13.4.aar' -OutFile $aar
}


$apk = Join-Path $download 'viet-nom-v1.0.11.apk'
if (!(Test-Path $apk)) {
  Invoke-WebRequest 'https://github.com/villager1314/Viet-Nom/releases/download/v1.0.11/viet-nom-v1.0.11.apk' -OutFile $apk
}
if ((Get-FileHash $apk -Algorithm SHA256).Hash -ne '86a10f8783841939d035610d25e916b1774de8ace4d98cd0398b4aaf3124ff4d') { throw 'Unexpected v1.0.11 APK checksum' }
$main = Join-Path $root 'android/app/src/main'
$zip = [IO.Compression.ZipFile]::OpenRead($apk)
try {
  foreach ($entry in @('assets/han-nom-khai.ttf', 'assets/app-icon.png')) {
    $target = if ($entry.EndsWith('.png')) { 'res/drawable-nodpi/nom_logo.png' } else { $entry }
    $dest = Join-Path $main $target
    New-Item -ItemType Directory -Force (Split-Path $dest) | Out-Null
    [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry($entry), $dest, $true)
  }
} finally { $zip.Dispose() }

# Unmodified Vietnamese Zipformer model, hynt / CC BY-NC-ND 4.0
$asr = 'sherpa-onnx-zipformer-vi-30M-int8-2026-02-09'
$archive = Join-Path $download "$asr.tar.bz2"
if (!(Test-Path $archive)) {
    Invoke-WebRequest "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$asr.tar.bz2" -OutFile $archive
}
if ((Get-FileHash $archive -Algorithm SHA256).Hash -ne 'da8b637947091829d7ee9eda23da2a4ec7caa399233a3f4e34eb719fb2ea6b9b') {
    throw 'Unexpected Vietnamese ASR archive'
}
tar -xf $archive -C $download
if ($LASTEXITCODE -ne 0) { throw 'Cannot extract ASR model' }
$target = Join-Path $root 'android/app/src/main/assets/vi-asr'
New-Item -ItemType Directory -Force $target | Out-Null
foreach ($file in @('encoder.int8.onnx','decoder.onnx','joiner.int8.onnx','tokens.txt','README.md','bpe.model')) {
    Copy-Item (Join-Path $download "$asr/$file") $target -Force
}
