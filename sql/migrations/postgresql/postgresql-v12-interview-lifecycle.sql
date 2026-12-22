-- ChuyenNghe V12: interview lifecycle scheduler
ALTER TABLE interviews ADD COLUMN IF NOT EXISTS reminder_sent_at timestamp NULL;
CREATE INDEX IF NOT EXISTS idx_interviews_status_scheduled ON interviews(status, scheduled_at);
