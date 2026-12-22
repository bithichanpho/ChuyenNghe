/* Chuyện Nghề — V9.1 interview notification detail link
   Chạy một lần trên SQL Server sau V9.
*/
IF COL_LENGTH('notifications', 'interview_id') IS NULL
BEGIN
    ALTER TABLE notifications ADD interview_id BIGINT NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_notifications_interview')
BEGIN
    ALTER TABLE notifications
      ADD CONSTRAINT FK_notifications_interview
      FOREIGN KEY (interview_id) REFERENCES interviews(id);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_notifications_interview' AND object_id = OBJECT_ID('notifications'))
BEGIN
    CREATE INDEX idx_notifications_interview ON notifications(interview_id);
END
GO
