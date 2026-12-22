/* Chuyện Nghề V9 - tài khoản profile + avatar + đặt lại mật khẩu.
   Idempotent: có thể chạy nhiều lần trên database đã ở V8. */

IF COL_LENGTH('dbo.users', 'avatar_stored_path') IS NULL
    ALTER TABLE dbo.users
    ADD avatar_stored_path nvarchar(500) NULL;

IF OBJECT_ID('dbo.password_reset_tokens', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.password_reset_tokens (
        id bigint IDENTITY(1,1) NOT NULL CONSTRAINT PK_password_reset_tokens PRIMARY KEY,
        user_id bigint NOT NULL,
        token nvarchar(100) NOT NULL,
        expires_at datetime2 NOT NULL,
        used_at datetime2 NULL,
        CONSTRAINT UQ_password_reset_tokens_token UNIQUE (token),
        CONSTRAINT FK_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES dbo.users(id)
    );
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_password_reset_token' AND object_id = OBJECT_ID('dbo.password_reset_tokens'))
    CREATE INDEX idx_password_reset_token ON dbo.password_reset_tokens(token);

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_password_reset_user' AND object_id = OBJECT_ID('dbo.password_reset_tokens'))
    CREATE INDEX idx_password_reset_user ON dbo.password_reset_tokens(user_id);

PRINT 'V9 profile + password reset migration completed.';
