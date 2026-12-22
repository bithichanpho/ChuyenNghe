param(
    [string]$OutputPath = (Join-Path (Split-Path $PSScriptRoot -Parent) "CNPM_CHUYENNGHE-source.zip")
)

$ErrorActionPreference = "Stop"
$projectRoot = (Resolve-Path (Split-Path $PSScriptRoot -Parent)).Path
$stagingRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("chuyennghe-package-" + [guid]::NewGuid())
$excludedDirectories = @('.git', '.idea', '.settings', '.vscode', 'bin', 'target', 'build', 'dist', 'data', 'uploads')

try {
    New-Item -ItemType Directory -Path $stagingRoot | Out-Null
    Get-ChildItem -LiteralPath $projectRoot -Force | Where-Object {
        $excludedDirectories -notcontains $_.Name -and
        ($_.Name -eq '.env.example' -or -not $_.Name.StartsWith('.env')) -and
        $_.Name -ne 'application-local.properties' -and
        $_.Name -ne (Split-Path $OutputPath -Leaf)
    } | ForEach-Object {
        Copy-Item -LiteralPath $_.FullName -Destination $stagingRoot -Recurse -Force
    }

    # Chặn cả artifact lồng sâu (ví dụ module/bin, module/target) và bytecode rơi ngoài các thư mục chuẩn.
    Get-ChildItem -LiteralPath $stagingRoot -Directory -Recurse -Force |
        Where-Object { $excludedDirectories -contains $_.Name } |
        Sort-Object { $_.FullName.Length } -Descending |
        Remove-Item -Recurse -Force
    Get-ChildItem -LiteralPath $stagingRoot -File -Recurse -Filter '*.class' -Force |
        Remove-Item -Force

    $resolvedOutput = [System.IO.Path]::GetFullPath($OutputPath)
    if (Test-Path -LiteralPath $resolvedOutput) { Remove-Item -LiteralPath $resolvedOutput -Force }
    $packageItems = Get-ChildItem -LiteralPath $stagingRoot -Force
    Compress-Archive -LiteralPath $packageItems.FullName -DestinationPath $resolvedOutput -Force
    Write-Host "Safe source package created: $resolvedOutput"
} finally {
    $safeTempRoot = [System.IO.Path]::GetFullPath([System.IO.Path]::GetTempPath())
    $resolvedStaging = [System.IO.Path]::GetFullPath($stagingRoot)
    if ($resolvedStaging.StartsWith($safeTempRoot, [System.StringComparison]::OrdinalIgnoreCase) -and
        (Test-Path -LiteralPath $resolvedStaging)) {
        Remove-Item -LiteralPath $resolvedStaging -Recurse -Force
    }
}
