# FINAL CODE AUDIT — Chuyện Nghề

## Baseline
Bản chuẩn cuối được lấy trực tiếp từ `CNPM_ChuyenNghe-main.zip` do nhóm cung cấp, giữ nguyên toàn bộ scope V20/hardening hiện có và chỉ áp dụng các sửa đổi cần thiết đã xác định.

## Đã merge / đã sửa

### 1. UserServiceTest
- Giữ nguyên toàn bộ mock và fixture của bản nhóm.
- Thay assertion `argThat(...)` với Java pattern matching bằng `ArgumentCaptor<CandidateAccountLockedEvent>` để tránh lỗi compile/parser trong Eclipse/STS.
- Giữ `findByIdForUpdate(...)` và các repository mocks cần thiết cho luồng lock account.

### 2. H2CompanyOwnerSchemaFix
- Giữ implementation hiện tại của bản nhóm.
- Đã kiểm tra không còn tham chiếu `TC.UNIQUE_INDEX_NAME` trong source/docs/sql.
- Implementation hiện tại dùng `INFORMATION_SCHEMA.CONSTRAINT_COLUMN_USAGE` cho H2 2.x.

### 3. DataSeeder
- Giữ Employer Owner cho `Thảo Mộc Việt`.
- Bổ sung `HIRE` recommendation cho các scorecard demo.
- Bổ sung scorecard `HIRE` cho vòng Marketing đã hoàn thành để dữ liệu demo nhất quán với điều kiện tạo Offer hiện hành.

### 4. SMTP / Email
- Không đưa credential thật vào source.
- Giữ Email Verification, Password Reset và Notification Email.
- Cập nhật `application-local.properties.example` thành template local hoàn chỉnh cho Gmail SMTP.

## Audit chức năng core

### Authentication / Account
- Register + email verification: có service, controller và token hash.
- Resend verification: có rate limit.
- Login / logout: có Spring Security.
- Forgot / reset password: có token hash, single-use và security-version invalidation.
- Account lock/unlock: có xử lý pipeline và khôi phục trạng thái trước lock.

### Candidate
- Onboarding/profile/CV.
- Search/filter/sort jobs.
- Apply bằng profile hoặc uploaded CV.
- Duplicate-open application protection.
- Reapply sau terminal attempt.
- Application timeline.
- Withdraw / Offer response.
- Interview confirm / decline / reschedule.
- Saved jobs.
- Notifications.

### Employer ATS
- Company/team/member roles.
- Job create/edit/resubmit/approve/reject/close/delete/force-close.
- Application search/filter/status/shortlist/favorite/talent pool.
- Multi-round interviews.
- Interviewer and candidate conflict checks.
- Candidate response and reschedule requests.
- Interview reminder / NO_SHOW.
- Scorecard by interview round.
- Offer validation + capacity warning.
- Offer acceptance/decline/expiry.
- Recruitment analytics.

### Admin / Automation
- Account search/filter/verify/lock/unlock.
- Job moderation and force close.
- Audit log.
- Job expiry.
- Interview lifecycle scheduler.
- Offer lifecycle scheduler.

## Business-rule consistency checks

- Job status transitions are centralized through `JobStateMachine`.
- Job `EXPIRED` blocks new applications but preserves the existing pipeline.
- Job `CLOSED` / `FORCE_CLOSE` ends open pipeline, cancels pending offers and active interviews.
- Admin reject of an edited active job does not terminate existing applications.
- Offer creation is allowed for an existing pipeline on `EXPIRED`, `REJECTED` and `PENDING_APPROVAL` when all offer prerequisites are met; `CLOSED` is blocked.
- Multiple pending offers are supported with capacity warning/confirmation.
- Accepted headcount reconciliation closes a filled job and handles remaining pipeline.
- Candidate lock terminates open pipeline, pending offers and future interviews.
- Reapply preserves old application attempts.
- Interview and offer response flows use consistent lock order.

## Security / hardening found in baseline

- Secure token hashing.
- Clock injection for deterministic expiry/scheduler tests.
- Security version for stale-session invalidation.
- Production safety guard.
- Bounded in-memory authentication rate limiter.
- Normalized unique company name.
- Application snapshot fields.
- Bulk notification read update.
- Optimistic locking on important entities/forms.
- Pessimistic locking for competing workflows.
- CV/avatar validation and path/symlink protection.

## Automated/static checks performed for this final package

- 126 Java main source files inspected.
- 39 Java test source files inspected.
- 35 Thymeleaf templates present.
- No stale `UNIQUE_INDEX_NAME` reference remains.
- SMTP starter remains in `pom.xml`.
- Email verification and password reset services remain present.
- No non-placeholder SMTP password was found in tracked `.properties/.yml/.yaml` files.
- No controller call to the intentionally deprecated unauthenticated two-argument `JobService.close/deleteJob` methods was found.
- No disabled/skipped tests were found in `src/test/java`.

## Remaining verification required on the developer machine

Full Maven runtime execution could not be completed in the audit container because Maven 3.9.16 and the project dependencies were not available locally and external dependency download was unavailable. Therefore this package should be verified locally with:

```powershell
.\mvnw.cmd clean test
```

Then run the application and manually verify at least:

1. Register Candidate -> receive verification email -> verify -> login.
2. Forgot Password -> receive reset email -> reset -> old session becomes invalid.
3. Employer registration/company verification flow.
4. Candidate apply -> screening -> interview round -> scorecard -> offer -> accept/decline.
5. Job expiry versus explicit close behavior.
6. Headcount full + multiple pending-offer warning.
7. Admin lock Candidate / Employer and reassignment behavior.

## Known design limits, not core bugs

- `COMPANY_MAIL_FROM` is a configured sender/alias; it is **not** read automatically from a Company email field because the current `Company` entity has no company-email field.
- In-memory auth rate limiting is suitable for a single local instance; distributed production deployments should use a shared store such as Redis.
- Some seed data timestamps use `LocalDateTime.now()` because they are demo-data generators; runtime business services use injected `Clock` where expiry/concurrency behavior matters.
- Chat, AI matching, multiple parallel CVs, Job Alert, HR onboarding, KYC doanh nghiệp and complete retention/anonymization are outside the current core scope.
