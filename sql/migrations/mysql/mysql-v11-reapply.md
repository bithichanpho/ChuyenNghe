# MySQL – Reapply support

MySQL does not provide PostgreSQL/SQL Server-style filtered/partial unique indexes.
The application service therefore enforces the rule inside the transaction while
locking the Job row first. Do **not** recreate the old unique index
`uk_applications_job_candidate`, because it would block reapply after a terminal
application.

For an existing MySQL database, drop the old unique index manually:

```sql
ALTER TABLE applications DROP INDEX uk_applications_job_candidate;
```

The service then guarantees:

- only one open application per `(job, candidate)`;
- reapply is allowed after `REJECTED` / `WITHDRAWN`;
- `ACCEPTED` blocks another application for the same job;
- a second concurrent apply is serialized by the existing Job pessimistic lock.
