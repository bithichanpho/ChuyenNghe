-- V9.8: interviewer scheduling conflict prevention + scorecard per Interview Round.
-- SQL Server. Run once when ddl-auto is validate/update managed manually.

IF COL_LENGTH('interviews', 'duration_minutes') IS NULL
BEGIN
    ALTER TABLE interviews ADD duration_minutes INT NOT NULL CONSTRAINT DF_interviews_duration_minutes DEFAULT 60;
END
GO

IF COL_LENGTH('candidate_evaluations', 'interview_id') IS NULL
BEGIN
    ALTER TABLE candidate_evaluations ADD interview_id BIGINT NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE name = 'FK_candidate_evaluations_interview')
BEGIN
    ALTER TABLE candidate_evaluations ADD CONSTRAINT FK_candidate_evaluations_interview
        FOREIGN KEY (interview_id) REFERENCES interviews(id);
END
GO

IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = 'uk_evaluation_application_evaluator' AND parent_object_id = OBJECT_ID('candidate_evaluations'))
BEGIN
    ALTER TABLE candidate_evaluations DROP CONSTRAINT uk_evaluation_application_evaluator;
END
GO

-- Best-effort backfill legacy application-level scorecards to the latest interview round.
-- Rows whose application has no interview remain NULL so the migration never invents a round.
UPDATE e
SET e.interview_id = x.interview_id
FROM candidate_evaluations e
CROSS APPLY (
    SELECT TOP (1) i.id AS interview_id
    FROM interviews i
    WHERE i.application_id = e.application_id
    ORDER BY i.round_number DESC, i.scheduled_at DESC, i.id DESC
) x
WHERE e.interview_id IS NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_evaluation_interview' AND object_id = OBJECT_ID('candidate_evaluations'))
BEGIN
    CREATE INDEX idx_evaluation_interview ON candidate_evaluations(interview_id);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'uk_evaluation_interview_evaluator' AND object_id = OBJECT_ID('candidate_evaluations'))
BEGIN
    CREATE UNIQUE INDEX uk_evaluation_interview_evaluator
        ON candidate_evaluations(interview_id, evaluator_id)
        WHERE interview_id IS NOT NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'idx_interviews_interviewer_schedule' AND object_id = OBJECT_ID('interviews'))
BEGIN
    CREATE INDEX idx_interviews_interviewer_schedule
        ON interviews(interviewer_user_id, status, scheduled_at);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_interviews_duration_minutes' AND parent_object_id = OBJECT_ID('interviews'))
BEGIN
    ALTER TABLE interviews ADD CONSTRAINT CK_interviews_duration_minutes CHECK (duration_minutes BETWEEN 30 AND 120);
END
GO
