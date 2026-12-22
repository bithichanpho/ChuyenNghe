/* Chuyện Nghề V7 - business rule hardening for an existing SQL Server database.
   Idempotent: safe to run more than once. */

IF COL_LENGTH('dbo.users','company_membership_status') IS NULL
    ALTER TABLE dbo.users ADD company_membership_status nvarchar(30) NOT NULL CONSTRAINT DF_users_company_membership_status DEFAULT 'NONE' WITH VALUES;
IF COL_LENGTH('dbo.users','version_no') IS NULL
    ALTER TABLE dbo.users ADD version_no bigint NOT NULL CONSTRAINT DF_users_version_no DEFAULT 0 WITH VALUES;
IF COL_LENGTH('dbo.companies','owner_id') IS NULL
    ALTER TABLE dbo.companies ADD owner_id bigint NULL;
IF COL_LENGTH('dbo.companies','version_no') IS NULL
    ALTER TABLE dbo.companies ADD version_no bigint NOT NULL CONSTRAINT DF_companies_version_no DEFAULT 0 WITH VALUES;
IF COL_LENGTH('dbo.jobs','quantity') IS NULL
    ALTER TABLE dbo.jobs ADD quantity int NOT NULL CONSTRAINT DF_jobs_quantity DEFAULT 1 WITH VALUES;
IF COL_LENGTH('dbo.jobs','version_no') IS NULL
    ALTER TABLE dbo.jobs ADD version_no bigint NOT NULL CONSTRAINT DF_jobs_version_no DEFAULT 0 WITH VALUES;
IF COL_LENGTH('dbo.applications','rejection_reason') IS NULL
    ALTER TABLE dbo.applications ADD rejection_reason nvarchar(1000) NULL;
IF COL_LENGTH('dbo.applications','version_no') IS NULL
    ALTER TABLE dbo.applications ADD version_no bigint NOT NULL CONSTRAINT DF_applications_version_no DEFAULT 0 WITH VALUES;
IF COL_LENGTH('dbo.interviews','candidate_responded_at') IS NULL
    ALTER TABLE dbo.interviews ADD candidate_responded_at datetime2 NULL;
IF COL_LENGTH('dbo.interviews','candidate_response_note') IS NULL
    ALTER TABLE dbo.interviews ADD candidate_response_note nvarchar(1000) NULL;
IF COL_LENGTH('dbo.interviews','reschedule_requested_at') IS NULL
    ALTER TABLE dbo.interviews ADD reschedule_requested_at datetime2 NULL;
IF COL_LENGTH('dbo.interviews','requested_scheduled_at') IS NULL
    ALTER TABLE dbo.interviews ADD requested_scheduled_at datetime2 NULL;
IF COL_LENGTH('dbo.interviews','reschedule_reason') IS NULL
    ALTER TABLE dbo.interviews ADD reschedule_reason nvarchar(1000) NULL;
IF COL_LENGTH('dbo.interviews','version_no') IS NULL
    ALTER TABLE dbo.interviews ADD version_no bigint NOT NULL CONSTRAINT DF_interviews_version_no DEFAULT 0 WITH VALUES;
IF COL_LENGTH('dbo.offers','version_no') IS NULL
    ALTER TABLE dbo.offers ADD version_no bigint NOT NULL CONSTRAINT DF_offers_version_no DEFAULT 0 WITH VALUES;

/* Existing accounts: preserve access; require the new approval workflow only for new requests. */
IF COL_LENGTH('dbo.users','email_verified') IS NOT NULL
    UPDATE dbo.users SET email_verified = 1 WHERE email_verified IS NULL;

/* Pick the oldest employer currently attached to each company as its initial owner. */
UPDATE c
SET c.owner_id = x.id
FROM dbo.companies c
CROSS APPLY (
    SELECT TOP 1 u.id
    FROM dbo.users u
    WHERE u.company_id = c.id AND u.role = 'EMPLOYER'
    ORDER BY u.created_at, u.id
) x
WHERE c.owner_id IS NULL;

UPDATE u
SET company_membership_status = CASE
    WHEN u.company_id IS NULL THEN 'NONE'
    WHEN c.owner_id = u.id THEN 'OWNER'
    ELSE 'ACTIVE'
END
FROM dbo.users u
LEFT JOIN dbo.companies c ON c.id = u.company_id
WHERE u.role = 'EMPLOYER';

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_companies_owner')
    ALTER TABLE dbo.companies ADD CONSTRAINT FK_companies_owner FOREIGN KEY (owner_id) REFERENCES dbo.users(id);

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UX_companies_owner_id' AND object_id = OBJECT_ID('dbo.companies'))
    CREATE UNIQUE INDEX UX_companies_owner_id ON dbo.companies(owner_id) WHERE owner_id IS NOT NULL;

PRINT 'V7 business rules migration completed.';
