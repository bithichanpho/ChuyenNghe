/* V9.4 - MySQL */
ALTER TABLE users ADD COLUMN company_member_role VARCHAR(30) NULL;

UPDATE users
SET company_member_role = CASE
    WHEN company_membership_status = 'OWNER' THEN 'OWNER'
    WHEN company_membership_status = 'ACTIVE' THEN 'RECRUITER'
    ELSE NULL
END
WHERE company_member_role IS NULL;

CREATE INDEX idx_users_company_membership_role
    ON users(company_id, company_membership_status, company_member_role);
