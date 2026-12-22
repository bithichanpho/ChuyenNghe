/* V9.3 - Multi-round interviews + candidate scorecard + shortlist/favorite + talent pool + advanced candidate search */
IF COL_LENGTH('applications','shortlisted') IS NULL ALTER TABLE applications ADD shortlisted bit NOT NULL CONSTRAINT DF_applications_shortlisted DEFAULT 0;
IF COL_LENGTH('applications','favorite') IS NULL ALTER TABLE applications ADD favorite bit NOT NULL CONSTRAINT DF_applications_favorite DEFAULT 0;
IF COL_LENGTH('applications','snapshot_experience_years') IS NULL ALTER TABLE applications ADD snapshot_experience_years int NULL;
IF COL_LENGTH('candidate_profiles','experience_years') IS NULL ALTER TABLE candidate_profiles ADD experience_years int NULL;

IF COL_LENGTH('interviews','round_number') IS NULL ALTER TABLE interviews ADD round_number int NOT NULL CONSTRAINT DF_interviews_round_number DEFAULT 1;
IF COL_LENGTH('interviews','round_title') IS NULL ALTER TABLE interviews ADD round_title nvarchar(120) NULL;

DECLARE @fk sysname;
SELECT TOP 1 @fk = kc.name FROM sys.key_constraints kc
JOIN sys.tables t ON kc.parent_object_id=t.object_id
JOIN sys.index_columns ic ON ic.object_id=t.object_id AND ic.index_id=kc.unique_index_id
JOIN sys.columns c ON c.object_id=t.object_id AND c.column_id=ic.column_id
WHERE t.name='interviews' AND kc.type='UQ' GROUP BY kc.name HAVING COUNT(*)=1 AND MAX(c.name)='application_id';
IF @fk IS NOT NULL EXEC('ALTER TABLE interviews DROP CONSTRAINT ['+@fk+']');

/* Trường hợp schema cũ dùng UNIQUE INDEX thay vì UNIQUE CONSTRAINT. */
DECLARE @oldIndex sysname;
SELECT TOP 1 @oldIndex = i.name
FROM sys.indexes i
JOIN sys.index_columns ic ON ic.object_id=i.object_id AND ic.index_id=i.index_id
JOIN sys.columns c ON c.object_id=i.object_id AND c.column_id=ic.column_id
WHERE i.object_id=OBJECT_ID('interviews')
  AND i.is_unique=1 AND i.is_primary_key=0 AND i.is_unique_constraint=0
GROUP BY i.name HAVING COUNT(*)=1 AND MAX(c.name)='application_id';
IF @oldIndex IS NOT NULL EXEC('DROP INDEX ['+@oldIndex+'] ON interviews');

IF NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE name='uk_interviews_application_round')
BEGIN
  ALTER TABLE interviews ADD CONSTRAINT uk_interviews_application_round UNIQUE(application_id, round_number);
END

IF OBJECT_ID('candidate_evaluations') IS NULL
BEGIN
CREATE TABLE candidate_evaluations (
 id bigint IDENTITY(1,1) NOT NULL PRIMARY KEY,
 application_id bigint NOT NULL, evaluator_id bigint NOT NULL,
 skill_score int NOT NULL DEFAULT 0, experience_score int NOT NULL DEFAULT 0, technical_score int NOT NULL DEFAULT 0, interview_score int NOT NULL DEFAULT 0, culture_fit_score int NOT NULL DEFAULT 0, comments nvarchar(2000) NULL,
 created_at datetime2 NOT NULL DEFAULT SYSDATETIME(), updated_at datetime2 NOT NULL DEFAULT SYSDATETIME(), version_no bigint NOT NULL DEFAULT 0,
 CONSTRAINT uk_evaluation_application_evaluator UNIQUE(application_id,evaluator_id),
 CONSTRAINT fk_evaluation_application FOREIGN KEY(application_id) REFERENCES applications(id),
 CONSTRAINT fk_evaluation_evaluator FOREIGN KEY(evaluator_id) REFERENCES users(id),
 CONSTRAINT ck_evaluation_scores CHECK(skill_score BETWEEN 0 AND 10 AND experience_score BETWEEN 0 AND 10 AND technical_score BETWEEN 0 AND 10 AND interview_score BETWEEN 0 AND 10 AND culture_fit_score BETWEEN 0 AND 10)
);
END

IF OBJECT_ID('company_talent_pool') IS NULL
BEGIN
CREATE TABLE company_talent_pool (
 id bigint IDENTITY(1,1) NOT NULL PRIMARY KEY, company_id bigint NOT NULL, candidate_id bigint NOT NULL, note nvarchar(1000) NULL, created_at datetime2 NOT NULL DEFAULT SYSDATETIME(), updated_at datetime2 NOT NULL DEFAULT SYSDATETIME(), version_no bigint NOT NULL DEFAULT 0,
 CONSTRAINT uk_company_talent_candidate UNIQUE(company_id,candidate_id),
 CONSTRAINT fk_talent_company FOREIGN KEY(company_id) REFERENCES companies(id),
 CONSTRAINT fk_talent_candidate FOREIGN KEY(candidate_id) REFERENCES users(id)
);
END


/* Index phục vụ tìm ứng viên server-side */
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_applications_job_status_applied' AND object_id=OBJECT_ID('applications'))
    CREATE INDEX idx_applications_job_status_applied ON applications(job_id,status,applied_at);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_applications_candidate_applied' AND object_id=OBJECT_ID('applications'))
    CREATE INDEX idx_applications_candidate_applied ON applications(candidate_id,applied_at);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_applications_shortlisted' AND object_id=OBJECT_ID('applications'))
    CREATE INDEX idx_applications_shortlisted ON applications(shortlisted);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_applications_favorite' AND object_id=OBJECT_ID('applications'))
    CREATE INDEX idx_applications_favorite ON applications(favorite);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name='idx_talent_pool_company_candidate' AND object_id=OBJECT_ID('company_talent_pool'))
    CREATE INDEX idx_talent_pool_company_candidate ON company_talent_pool(company_id,candidate_id);
