# Architecture — Chuyện Nghề

## 1. Layered architecture

```text
Thymeleaf View
      ↓
Controller
      ↓
Service / Domain rules
      ↓
Repository
      ↓
Database
```

Nguyên tắc: **Controller → Service → Repository → Database**. Controller không truy cập Repository trực tiếp.

## 2. Package map

- `controller/`: HTTP/Web flow.
- `dto/request/`: input form và Bean Validation.
- `service/`: nghiệp vụ, transaction, locking, notification/audit orchestration.
- `repository/`: Spring Data JPA query và locking.
- `model/entity/`: entity và enum trạng thái.
- `security/`: authentication failure/success, rate limit, account-state enforcement.
- `config/`: scheduling, seed, security configuration, startup compatibility tasks.
- `event/`: domain events.
- `validation/`: cross-field/custom validation.
- `common/`: exception và utility dùng chung.

## 3. Core domain

```text
User
 ├── CandidateProfile
 └── Company membership

Company
 └── Job
      └── Application
           ├── ApplicationStatusHistory
           ├── ApplicationEvent
           ├── Interview (1..N rounds)
           │     └── CandidateEvaluation
           └── Offer (0..1 active record)

Company
 └── CompanyTalentPoolEntry

User
 └── SavedJob
```

## 4. Concurrency policy

- `Job` là aggregate lock quan trọng khi xử lý Apply, Offer/Headcount và các thay đổi cạnh tranh.
- Offer response/expiry dùng lock order `Job → Offer`.
- Candidate interview response/scheduler dùng `Candidate → Job → Application → Interviewer → Interview`.
- Optimistic `version` được truyền từ form đối với các thao tác edit/moderation cần phát hiện stale update.
- DB unique indexes bảo vệ invariant cuối cùng ở các quan hệ một-lần/attempt đang mở.

## 5. Scheduler

- `InterviewLifecycleScheduler`: reminder và auto `NO_SHOW`, chu kỳ 5 phút.
- `OfferLifecycleScheduler`: reminder/expiry, chu kỳ 10 phút.
- `JobExpiryScheduler`: đồng bộ trạng thái Job theo deadline.

## 6. Database

- Local/test: H2.
- Main deployment profile: SQL Server.
- Optional: MySQL/PostgreSQL/Supabase.
- Dev dùng `ddl-auto=update`; production nên dùng `validate` + migration tool nếu triển khai lâu dài.
- Migrations cho DB hiện hữu được tổ chức trong `sql/migrations/`.

## 7. File storage

`FileStorageService` chịu trách nhiệm validation, generated filename, root whitelist, path/symlink checks và cleanup theo transaction.

## 8. Không đưa nghiệp vụ vào View

Template chỉ hiển thị trạng thái/quyền đã được Service/Controller chuẩn bị. Không dùng JavaScript/Thymeleaf để thay thế authorization hoặc business validation server-side.
