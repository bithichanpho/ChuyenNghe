# Chạy nhanh với H2 — không cần cài database, dữ liệu mẫu tự sinh lần đầu.
# Dùng:  Double-click hoặc:  powershell -ExecutionPolicy Bypass -File deploy\start-dev.ps1
Set-Location (Join-Path $PSScriptRoot '..')
Write-Host 'Khoi dong Chuyen Nghe (profile H2)...' -ForegroundColor Cyan
.\mvnw.cmd spring-boot:run
