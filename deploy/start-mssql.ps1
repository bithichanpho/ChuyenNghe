# Chạy với SQL Server (database chính).
# Trước khi chạy: sửa user/pass trong src/main/resources/application-mssql.yml
#                 và chạy sql/mssql-tao-database.sql một lần trong SSMS.
Set-Location (Join-Path $PSScriptRoot '..')
Write-Host 'Khoi dong Chuyen Nghe (profile mssql - SQL Server)...' -ForegroundColor Cyan
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=mssql"
