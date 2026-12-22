/* V9.4 - Team roles for employer accounts. Safe for existing SQL Server DBs. */
IF COL_LENGTH('dbo.users', 'company_member_role') IS NULL
BEGIN
    ALTER TABLE dbo.users ADD company_member_role NVARCHAR(30) NULL;
END;

/* Existing ACTIVE members keep the pre-V9.4 behavior as Recruiter; OWNER remains OWNER. */
UPDATE u
SET company_member_role = CASE
    WHEN company_membership_status = 'OWNER' THEN 'OWNER'
    WHEN company_membership_status = 'ACTIVE' THEN 'RECRUITER'
    ELSE NULL
END
FROM dbo.users u
WHERE company_member_role IS NULL;

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'idx_users_company_membership_role'
      AND object_id = OBJECT_ID('dbo.users')
)
BEGIN
    CREATE INDEX idx_users_company_membership_role
    ON dbo.users(company_id, company_membership_status, company_member_role);
END
GO
