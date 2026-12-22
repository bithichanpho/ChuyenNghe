/*
 ChuyenNghe FINAL - SQL Server performance hardening
 Safe to run repeatedly. Run after the base/ATS tables exist.
 These indexes complement the JPA @Index declarations and are safe to apply
 before switching an existing database to ddl-auto=validate.
*/

IF OBJECT_ID('dbo.jobs', 'U') IS NOT NULL
BEGIN
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_job_status_posted' AND object_id=OBJECT_ID('dbo.jobs'))
        CREATE INDEX idx_job_status_posted ON dbo.jobs(status, posted_at);

    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_job_company_status' AND object_id=OBJECT_ID('dbo.jobs'))
        CREATE INDEX idx_job_company_status ON dbo.jobs(company_id, status);

    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_job_location_industry' AND object_id=OBJECT_ID('dbo.jobs'))
        CREATE INDEX idx_job_location_industry ON dbo.jobs(location, industry);

    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_job_deadline_status' AND object_id=OBJECT_ID('dbo.jobs'))
        CREATE INDEX idx_job_deadline_status ON dbo.jobs(deadline, status);
END;
GO

PRINT 'ChuyenNghe FINAL hardening indexes are ready.';

IF OBJECT_ID('dbo.candidate_evaluations', 'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.candidate_evaluations', 'recommendation') IS NULL
        ALTER TABLE dbo.candidate_evaluations ADD recommendation varchar(20) NULL;
END;
GO

PRINT 'ChuyenNghe FINAL edge-hardening scorecard recommendation column is ready.';
