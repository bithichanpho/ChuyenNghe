-- Kiểm tra duplicate trước; không xóa/gộp dữ liệu tự động.
SELECT id, CAST(LOWER(LTRIM(RTRIM(REPLACE(REPLACE(REPLACE(name, CHAR(9), ' '), CHAR(10), ' '), CHAR(13), ' ')))) AS NVARCHAR(150)) AS canonical_name
INTO #company_normalized FROM companies;
WHILE EXISTS (SELECT 1 FROM #company_normalized WHERE canonical_name LIKE '%  %')
    UPDATE #company_normalized SET canonical_name = REPLACE(canonical_name, '  ', ' ') WHERE canonical_name LIKE '%  %';
SELECT canonical_name,COUNT(*) FROM #company_normalized GROUP BY canonical_name HAVING COUNT(*)>1;
SELECT interview_id,evaluator_id,COUNT(*) FROM candidate_evaluations WHERE interview_id IS NOT NULL GROUP BY interview_id,evaluator_id HAVING COUNT(*)>1;
ALTER TABLE users ADD security_version BIGINT NOT NULL CONSTRAINT df_users_security_version DEFAULT 0;
ALTER TABLE companies ADD normalized_name NVARCHAR(150) NULL;
UPDATE c SET normalized_name=n.canonical_name FROM companies c JOIN #company_normalized n ON n.id=c.id WHERE c.normalized_name IS NULL;
DROP TABLE #company_normalized;
ALTER TABLE companies ALTER COLUMN normalized_name NVARCHAR(150) NOT NULL;
ALTER TABLE companies ADD CONSTRAINT uk_companies_normalized_name UNIQUE (normalized_name);
ALTER TABLE applications ADD snapshot_job_title NVARCHAR(200),snapshot_company_name NVARCHAR(150),snapshot_job_location NVARCHAR(120),snapshot_employment_type NVARCHAR(30),snapshot_salary_text NVARCHAR(100);
-- V9.8 đã tạo filtered unique index uk_evaluation_interview_evaluator cho cặp này.
