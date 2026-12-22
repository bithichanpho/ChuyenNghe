-- Tài khoản cũ để NULL: không suy diễn consent hồi tố.
ALTER TABLE users ADD
    terms_accepted_at DATETIME2 NULL,
    terms_version NVARCHAR(30) NULL,
    privacy_version NVARCHAR(30) NULL;
