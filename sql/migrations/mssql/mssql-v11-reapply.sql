/*
 * Chuyện Nghề - Reapply support
 *
 * Business rule:
 * - An applicant may submit a new application for the same job after the previous
 *   application reaches a terminal state (REJECTED or WITHDRAWN). A WITHDRAWN
 *   application whose Offer is DECLINED is also terminal and may be retried.
 * - Only one non-terminal application may exist for a job/candidate pair.
 * - ACCEPTED is terminal and blocks reapply for the same job.
 *
 * Run once against an existing SQL Server database.
 */

IF EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'uk_applications_job_candidate'
      AND object_id = OBJECT_ID('dbo.applications')
)
    DROP INDEX [uk_applications_job_candidate] ON [dbo].[applications];
GO

IF EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'uk_applications_job_candidate_active'
      AND object_id = OBJECT_ID('dbo.applications')
)
    DROP INDEX [uk_applications_job_candidate_active] ON [dbo].[applications];
GO

CREATE UNIQUE INDEX [uk_applications_job_candidate_active]
    ON [dbo].[applications]([job_id], [candidate_id])
    WHERE [status] IN ('SUBMITTED', 'SCREENING', 'INTERVIEW', 'OFFER');
GO
