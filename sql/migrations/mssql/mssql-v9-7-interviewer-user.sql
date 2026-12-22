-- v9.7: Gắn interviewer của Interview với tài khoản User.
-- SQL Server; có thể chạy lại an toàn.
IF COL_LENGTH('interviews', 'interviewer_user_id') IS NULL
BEGIN
    ALTER TABLE interviews ADD interviewer_user_id BIGINT NULL;
END
GO
IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_interviews_interviewer_user')
BEGIN
    ALTER TABLE interviews ADD CONSTRAINT FK_interviews_interviewer_user
        FOREIGN KEY (interviewer_user_id) REFERENCES users(id);
END
GO
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_interviews_interviewer_user')
BEGIN
    CREATE INDEX idx_interviews_interviewer_user ON interviews(interviewer_user_id);
END
GO

-- Backfill an toàn cho dữ liệu legacy: chỉ tự gắn khi cùng công ty có đúng 1
-- User EMPLOYER đang hoạt động có full_name trùng snapshot interviewer.
-- Trường hợp tên trùng/không rõ ràng sẽ giữ nguyên snapshot để tránh gắn nhầm.
;WITH Matches AS (
    SELECT i.id AS interview_id,
           u.id AS user_id,
           COUNT(*) OVER (PARTITION BY i.id) AS match_count
    FROM interviews i
    JOIN applications a ON a.id = i.application_id
    JOIN jobs j ON j.id = a.job_id
    JOIN users u ON u.company_id = j.company_id
        AND LOWER(LTRIM(RTRIM(u.full_name))) = LOWER(LTRIM(RTRIM(i.interviewer)))
    WHERE i.interviewer_user_id IS NULL
      AND i.interviewer IS NOT NULL
      AND LTRIM(RTRIM(i.interviewer)) <> ''
      AND u.role = 'EMPLOYER'
      AND u.status = 'ACTIVE'
      AND u.company_membership_status IN ('OWNER', 'ACTIVE')
      AND (u.company_member_role IS NULL OR u.company_member_role IN ('OWNER', 'RECRUITER', 'INTERVIEWER'))
)
UPDATE i
SET interviewer_user_id = m.user_id
FROM interviews i
JOIN Matches m ON m.interview_id = i.id
WHERE m.match_count = 1
  AND i.interviewer_user_id IS NULL;
GO
