/* Chuyện Nghề - Reapply support (PostgreSQL) */
DROP INDEX IF EXISTS uk_applications_job_candidate;
DROP INDEX IF EXISTS uk_applications_job_candidate_active;
CREATE UNIQUE INDEX uk_applications_job_candidate_active
    ON applications(job_id, candidate_id)
    WHERE status IN ('SUBMITTED', 'SCREENING', 'INTERVIEW', 'OFFER');
