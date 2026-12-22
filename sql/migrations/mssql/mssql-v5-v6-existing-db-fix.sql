/*
  ChuyenNghe V5/V6 - migration cho database SQL Server đã có dữ liệu.
  Dùng khi Hibernate ddl-auto=update báo lỗi không thể thêm cột NOT NULL vào bảng không rỗng.
  Script idempotent: chạy lại nhiều lần không gây lỗi.

  Sau khi chạy script này, có thể tiếp tục dùng ddl-auto=update trong môi trường local.
*/

/* V5 - email verification */
IF COL_LENGTH('dbo.users', 'email_verified') IS NULL
BEGIN
    ALTER TABLE dbo.users ADD email_verified BIT NOT NULL
        CONSTRAINT DF_users_email_verified DEFAULT (1) WITH VALUES;
END;
GO

IF COL_LENGTH('dbo.users', 'email_verified_at') IS NULL
BEGIN
    ALTER TABLE dbo.users ADD email_verified_at DATETIME2 NULL;
END;
GO

UPDATE dbo.users
SET email_verified_at = ISNULL(email_verified_at, created_at)
WHERE email_verified = 1 AND email_verified_at IS NULL;
GO

/* V5 - candidate onboarding */
IF COL_LENGTH('dbo.candidate_profiles', 'onboarding_completed') IS NULL
BEGIN
    ALTER TABLE dbo.candidate_profiles ADD onboarding_completed BIT NOT NULL
        CONSTRAINT DF_candidate_profiles_onboarding_completed DEFAULT (1) WITH VALUES;
END;
GO

/* V5 - source of application submission */
IF COL_LENGTH('dbo.applications', 'submission_type') IS NULL
BEGIN
    ALTER TABLE dbo.applications ADD submission_type NVARCHAR(30) NOT NULL
        CONSTRAINT DF_applications_submission_type DEFAULT (N'WEB_PROFILE') WITH VALUES;
END;
GO

/* V5 - verification tokens */
IF OBJECT_ID('dbo.email_verification_tokens', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.email_verification_tokens (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        user_id BIGINT NOT NULL,
        token NVARCHAR(80) NOT NULL,
        expires_at DATETIME2 NOT NULL,
        used_at DATETIME2 NULL,
        created_at DATETIME2 NOT NULL
            CONSTRAINT DF_email_verification_tokens_created_at_v5_fix DEFAULT SYSDATETIME(),
        CONSTRAINT FK_email_verification_tokens_user_v5_fix
            FOREIGN KEY (user_id) REFERENCES dbo.users(id),
        CONSTRAINT UQ_email_verification_token_v5_fix UNIQUE (token)
    );
END;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'IX_email_verification_tokens_user_id'
      AND object_id = OBJECT_ID('dbo.email_verification_tokens')
)
BEGIN
    CREATE INDEX IX_email_verification_tokens_user_id
        ON dbo.email_verification_tokens(user_id);
END;
GO

/* V6 - notification email delivery state */
IF COL_LENGTH('dbo.notifications', 'email_sent_at') IS NULL
BEGIN
    ALTER TABLE dbo.notifications ADD email_sent_at DATETIME2 NULL;
END;
GO

IF COL_LENGTH('dbo.notifications', 'email_error') IS NULL
BEGIN
    ALTER TABLE dbo.notifications ADD email_error NVARCHAR(1000) NULL;
END;
GO

PRINT 'ChuyenNghe V5/V6 existing-DB migration completed.';
