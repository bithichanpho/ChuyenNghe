-- ChuyenNghe V12: interview lifecycle scheduler
-- MySQL 8.x
ALTER TABLE interviews ADD COLUMN IF NOT EXISTS reminder_sent_at datetime(6) NULL;
CREATE INDEX idx_interviews_status_scheduled ON interviews(status, scheduled_at);
