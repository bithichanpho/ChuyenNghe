-- Kiểm tra duplicate trước; không xóa/gộp dữ liệu tự động.
SELECT lower(regexp_replace(btrim(name), '\s+', ' ', 'g')) AS canonical_name, count(*)
FROM companies GROUP BY canonical_name HAVING count(*) > 1;
SELECT interview_id,evaluator_id,count(*) FROM candidate_evaluations WHERE interview_id IS NOT NULL GROUP BY interview_id,evaluator_id HAVING count(*) > 1;
ALTER TABLE users ADD COLUMN security_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE companies ADD COLUMN normalized_name VARCHAR(150);
UPDATE companies SET normalized_name=lower(regexp_replace(btrim(name), '\s+', ' ', 'g')) WHERE normalized_name IS NULL;
ALTER TABLE companies ALTER COLUMN normalized_name SET NOT NULL;
ALTER TABLE companies ADD CONSTRAINT uk_companies_normalized_name UNIQUE (normalized_name);
ALTER TABLE applications ADD COLUMN snapshot_job_title VARCHAR(200), ADD COLUMN snapshot_company_name VARCHAR(150), ADD COLUMN snapshot_job_location VARCHAR(120), ADD COLUMN snapshot_employment_type VARCHAR(30), ADD COLUMN snapshot_salary_text VARCHAR(100);
ALTER TABLE candidate_evaluations ADD CONSTRAINT uk_candidate_evaluation_interview_evaluator UNIQUE (interview_id,evaluator_id);
