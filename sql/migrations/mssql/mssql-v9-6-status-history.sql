/* V9.6 — lịch sử transition Application cho recruitment analytics event-based. */
IF OBJECT_ID('dbo.application_status_history', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.application_status_history (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        application_id BIGINT NOT NULL,
        from_status NVARCHAR(30) NULL,
        to_status NVARCHAR(30) NOT NULL,
        actor_id BIGINT NULL,
        event_time DATETIME2 NOT NULL,
        note NVARCHAR(1000) NULL
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_application_status_history_application')
    ALTER TABLE dbo.application_status_history ADD CONSTRAINT FK_application_status_history_application FOREIGN KEY (application_id) REFERENCES dbo.applications(id);

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_application_status_history_actor')
    ALTER TABLE dbo.application_status_history ADD CONSTRAINT FK_application_status_history_actor FOREIGN KEY (actor_id) REFERENCES dbo.users(id);

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_application_status_history_application_time' AND object_id = OBJECT_ID('dbo.application_status_history'))
    CREATE INDEX IX_application_status_history_application_time ON dbo.application_status_history(application_id, event_time);

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'IX_application_status_history_to_status_time' AND object_id = OBJECT_ID('dbo.application_status_history'))
    CREATE INDEX IX_application_status_history_to_status_time ON dbo.application_status_history(to_status, event_time);
