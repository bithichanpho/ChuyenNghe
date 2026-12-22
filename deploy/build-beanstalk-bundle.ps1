# Dong goi ung dung thanh file zip de upload len Elastic Beanstalk (Windows PowerShell).
# Ket qua: target\chuyennghe-beanstalk.zip  (chuyennghe.jar + Procfile + .platform)
# Luu y: KHONG dung Compress-Archive (ban cu tao duong dan dung dau \ lam Beanstalk doc sai thu muc .platform).
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")

& .\mvnw.cmd -B -q clean package -DskipTests
if ($LASTEXITCODE -ne 0) { throw "Build Maven that bai" }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = Join-Path (Get-Location) "target\chuyennghe-beanstalk.zip"
if (Test-Path $out) { Remove-Item $out -Force }

$zip = [System.IO.Compression.ZipFile]::Open($out, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    function Add-Entry($path, $entryName) {
        [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $path, $entryName, [System.IO.Compression.CompressionLevel]::Optimal)
    }
    Add-Entry (Resolve-Path "target\chuyennghe.jar").Path "chuyennghe.jar"
    Add-Entry (Resolve-Path "Procfile").Path "Procfile"
    foreach ($dir in @(".platform")) {
        $root = (Resolve-Path $dir).Path
        Get-ChildItem $root -Recurse -File | ForEach-Object {
            $rel = $_.FullName.Substring($root.Length).TrimStart('\','/') -replace '\\','/'
            Add-Entry $_.FullName "$dir/$rel"
        }
    }
} finally { $zip.Dispose() }

Write-Host "Da tao: $out"
$z = [System.IO.Compression.ZipFile]::OpenRead($out)
$z.Entries | ForEach-Object { Write-Host "  $($_.FullName)" }
$z.Dispose()
