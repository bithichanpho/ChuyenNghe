-- Kiểm tra duplicate trước; không xóa/gộp dữ liệu tự động.
SELECT LOWER(REGEXP_REPLACE(TRIM(name), '[[:space:]]+', ' ')) AS canonical_name, COUNT(*)
FROM companies GROUP BY canonical_name HAVING COUNT(*) > 1;
SELECT interview_id, evaluator_id, COUNT(*) FROM candidate_evaluations WHERE interview_id IS NOT NULL GROUP BY interview_id, evaluator_id HAVING COUNT(*) > 1;
ALTER TABLE users ADD COLUMN security_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN normalized_name VARCHAR(150) NULL;
UPDATE companies SET normalized_name=LOWER(REGEXP_REPLACE(TRIM(name), '[[:space:]]+', ' ')) WHERE normalized_name IS NULL;
ALTER TABLE companies MODIFY normalized_name VARCHAR(150) NOT NULL;
ALTER TABLE companies ADD CONSTRAINT uk_companies_normalized_name UNIQUE (normalized_name);
ALTER TABLE applications ADD COLUMN snapshot_job_title VARCHAR(200), ADD COLUMN snapshot_company_name VARCHAR(150), ADD COLUMN snapshot_job_location VARCHAR(120), ADD COLUMN snapshot_employment_type VARCHAR(30), ADD COLUMN snapshot_salary_text VARCHAR(100);
ALTER TABLE candidate_evaluations ADD CONSTRAINT uk_candidate_evaluation_interview_evaluator UNIQUE (interview_id,evaluator_id);
