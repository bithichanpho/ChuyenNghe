/* Chuyện Nghề V8 - hardening delta for an existing SQL Server database.
   Idempotent: safe to run repeatedly after V7. */

IF COL_LENGTH('dbo.candidate_profiles','version_no') IS NULL
    ALTER TABLE dbo.candidate_profiles
    ADD version_no bigint NOT NULL
        CONSTRAINT DF_candidate_profiles_version_no DEFAULT 0 WITH VALUES;

PRINT 'V8 business hardening migration completed.';
