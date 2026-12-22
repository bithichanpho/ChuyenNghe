-- ChuyenNghe V12: interview lifecycle scheduler
-- Adds a nullable timestamp used to ensure the 24h reminder is sent once per scheduled slot.
IF COL_LENGTH('dbo.interviews', 'reminder_sent_at') IS NULL
BEGIN
    ALTER TABLE dbo.interviews ADD reminder_sent_at datetime2(6) NULL;
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'idx_interviews_status_scheduled'
      AND object_id = OBJECT_ID('dbo.interviews')
)
BEGIN
    CREATE INDEX idx_interviews_status_scheduled
        ON dbo.interviews(status, scheduled_at);
END
GO
