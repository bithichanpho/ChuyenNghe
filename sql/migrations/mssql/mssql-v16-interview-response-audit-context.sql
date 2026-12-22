-- V16: Lưu loại phản hồi lịch phỏng vấn và company context bất biến cho audit log.
IF COL_LENGTH('interviews', 'candidate_response_type') IS NULL
    ALTER TABLE interviews ADD candidate_response_type NVARCHAR(20) NULL;

IF COL_LENGTH('audit_logs', 'company_context_id') IS NULL
    ALTER TABLE audit_logs ADD company_context_id BIGINT NULL;

-- Không suy diễn lịch sử từ company hiện tại của actor/target; log cũ thiếu bằng chứng bất biến giữ NULL.
UPDATE l
SET company_context_id = l.entity_id
FROM audit_logs l
WHERE l.company_context_id IS NULL
  AND l.entity_type = 'COMPANY'
  AND EXISTS (SELECT 1 FROM companies c WHERE c.id = l.entity_id);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'idx_audit_logs_company_context'
      AND object_id = OBJECT_ID('audit_logs')
)
    CREATE INDEX idx_audit_logs_company_context ON audit_logs(company_context_id);
