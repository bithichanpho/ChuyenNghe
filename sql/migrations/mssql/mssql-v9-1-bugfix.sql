-- V9.1 bugfix: Job.rejection_reason mở rộng 500 -> 1000 ký tự (khớp giới hạn nhập của admin).
-- Chạy một lần trên database ChuyenNghe (idempotent).
IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID('jobs') AND name = 'rejection_reason' AND max_length < 2000 AND max_length <> -1)
    ALTER TABLE jobs ALTER COLUMN rejection_reason NVARCHAR(1000) NULL;
