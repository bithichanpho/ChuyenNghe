/*
  Chuyện Nghề V4 — Microsoft SQL Server migration
  Chạy trên database ChuyenNghe sau khi backup.
  Script idempotent: chỉ thêm cột/bảng/index nếu chưa có.
*/

IF COL_LENGTH('candidate_profiles', 'cv_original_name') IS NULL
    ALTER TABLE candidate_profiles ADD cv_original_name NVARCHAR(255) NULL;
IF COL_LENGTH('candidate_profiles', 'cv_stored_path') IS NULL
    ALTER TABLE candidate_profiles ADD cv_stored_path NVARCHAR(500) NULL;
IF COL_LENGTH('candidate_profiles', 'cv_uploaded_at') IS NULL
    ALTER TABLE candidate_profiles ADD cv_uploaded_at DATETIME2 NULL;

IF COL_LENGTH('applications', 'snapshot_cv_original_name') IS NULL
    ALTER TABLE applications ADD snapshot_cv_original_name NVARCHAR(255) NULL;
IF COL_LENGTH('applications', 'snapshot_cv_stored_path') IS NULL
    ALTER TABLE applications ADD snapshot_cv_stored_path NVARCHAR(500) NULL;

IF OBJECT_ID('interviews', 'U') IS NULL
BEGIN
    CREATE TABLE interviews (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        application_id BIGINT NOT NULL,
        scheduled_at DATETIME2 NOT NULL,
        location NVARCHAR(250) NULL,
        meeting_url NVARCHAR(500) NULL,
        interviewer NVARCHAR(150) NULL,
        note NVARCHAR(2000) NULL,
        status NVARCHAR(30) NOT NULL,
        result NVARCHAR(1000) NULL,
        created_at DATETIME2 NOT NULL,
        updated_at DATETIME2 NOT NULL,
        CONSTRAINT uk_interviews_application UNIQUE (application_id),
        CONSTRAINT fk_interviews_application FOREIGN KEY (application_id) REFERENCES applications(id)
    );
END;

IF OBJECT_ID('offers', 'U') IS NULL
BEGIN
    CREATE TABLE offers (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        application_id BIGINT NOT NULL,
        salary INT NOT NULL,
        start_date DATE NOT NULL,
        expires_at DATETIME2 NOT NULL,
        benefits NVARCHAR(1200) NULL,
        contract_type NVARCHAR(80) NULL,
        note NVARCHAR(2000) NULL,
        status NVARCHAR(30) NOT NULL,
        created_at DATETIME2 NOT NULL,
        updated_at DATETIME2 NOT NULL,
        CONSTRAINT uk_offers_application UNIQUE (application_id),
        CONSTRAINT fk_offers_application FOREIGN KEY (application_id) REFERENCES applications(id)
    );
END;

IF OBJECT_ID('notifications', 'U') IS NULL
BEGIN
    CREATE TABLE notifications (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        recipient_id BIGINT NOT NULL,
        type NVARCHAR(30) NOT NULL,
        title NVARCHAR(200) NOT NULL,
        message NVARCHAR(1000) NOT NULL,
        link NVARCHAR(500) NULL,
        read_at DATETIME2 NULL,
        created_at DATETIME2 NOT NULL,
        CONSTRAINT fk_notifications_recipient FOREIGN KEY (recipient_id) REFERENCES users(id)
    );
END;

IF OBJECT_ID('audit_logs', 'U') IS NULL
BEGIN
    CREATE TABLE audit_logs (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        actor_id BIGINT NULL,
        actor_email NVARCHAR(150) NULL,
        actor_name NVARCHAR(120) NULL,
        action NVARCHAR(80) NOT NULL,
        entity_type NVARCHAR(50) NOT NULL,
        entity_id BIGINT NULL,
        old_value NVARCHAR(2000) NULL,
        new_value NVARCHAR(2000) NULL,
        reason NVARCHAR(1000) NULL,
        created_at DATETIME2 NOT NULL,
        CONSTRAINT fk_audit_logs_actor FOREIGN KEY (actor_id) REFERENCES users(id)
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_notifications_recipient_created' AND object_id = OBJECT_ID('notifications'))
    CREATE INDEX idx_notifications_recipient_created ON notifications(recipient_id, created_at);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_audit_logs_created' AND object_id = OBJECT_ID('audit_logs'))
    CREATE INDEX idx_audit_logs_created ON audit_logs(created_at);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_audit_logs_entity' AND object_id = OBJECT_ID('audit_logs'))
    CREATE INDEX idx_audit_logs_entity ON audit_logs(entity_type, entity_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_interviews_scheduled' AND object_id = OBJECT_ID('interviews'))
    CREATE INDEX idx_interviews_scheduled ON interviews(scheduled_at);

/* Entity annotations already enforce these on fresh schema. Add them manually for legacy DBs when absent. */
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'uk_applications_job_candidate' AND object_id = OBJECT_ID('applications'))
    CREATE UNIQUE INDEX uk_applications_job_candidate ON applications(job_id, candidate_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'uk_companies_name_ci' AND object_id = OBJECT_ID('companies'))
    CREATE UNIQUE INDEX uk_companies_name_ci ON companies(name);

PRINT 'ChuyenNghe V4 migration completed.';
