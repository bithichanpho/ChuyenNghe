-- ============================================================
--  Chuyện Nghề — Tạo database trên Microsoft SQL Server
--  Cách chạy: mở SQL Server Management Studio (SSMS) → New Query → dán toàn bộ file này → Execute (F5)
-- ============================================================

-- 1) Tạo database (bỏ qua nếu đã tồn tại)
IF DB_ID('ChuyenNghe') IS NULL
BEGIN
    CREATE DATABASE ChuyenNghe;
END
GO

-- 2) (Tuỳ chọn) Tạo tài khoản đăng nhập cho ứng dụng
--    Đổi mật khẩu trước khi dùng, và cập nhật lại trong application-mssql.yml
-- IF NOT EXISTS (SELECT 1 FROM sys.server_principals WHERE name = 'chuyennghe')
-- BEGIN
--     CREATE LOGIN chuyennghe WITH PASSWORD = 'DoiMatKhau@123', CHECK_POLICY = OFF;
--     USE ChuyenNghe;
--     CREATE USER chuyennghe FOR LOGIN chuyennghe;
--     ALTER ROLE db_owner ADD MEMBER chuyennghe;
-- END
-- GO

-- 3) Kiểm tra: các bảng (users, companies, jobs, applications, ...) sẽ được
--    ứng dụng Spring Boot tự tạo khi chạy lần đầu (ddl-auto: update).
--    Sau khi chạy app, có thể kiểm tra:
-- USE ChuyenNghe;
-- SELECT name FROM sys.tables ORDER BY name;
