-- V16: Lưu loại phản hồi lịch phỏng vấn và company context bất biến cho audit log.
ALTER TABLE interviews ADD COLUMN IF NOT EXISTS candidate_response_type VARCHAR(20) NULL;
ALTER TABLE audit_logs ADD COLUMN IF NOT EXISTS company_context_id BIGINT NULL;
-- Không suy diễn lịch sử từ company hiện tại của actor/target; log cũ thiếu bằng chứng bất biến giữ NULL.
UPDATE audit_logs l
SET company_context_id = l.entity_id
WHERE l.company_context_id IS NULL
  AND l.entity_type = 'COMPANY'
  AND EXISTS (SELECT 1 FROM companies c WHERE c.id = l.entity_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_company_context ON audit_logs(company_context_id);
