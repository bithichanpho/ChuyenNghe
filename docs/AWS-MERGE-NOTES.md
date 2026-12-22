# Ghi chú ghép: mã nguồn mới nhất (src cũ) + lớp AWS

**Nền** là `src` cũ (V16: legal consent, scheduler interview/offer/headcount, AdminReadService, trang admin chi tiết,
`ProductionSafetyGuard`...). **Lớp AWS** (từ bản `ChuyenNghe-SpringBoot-AWS`) được gắn lên trên:

| Thành phần | Nội dung |
|---|---|
| `service/FileStorageService` | Đổi từ class sang **interface** (cùng chữ ký phương thức nên các nơi gọi không phải sửa) |
| `service/LocalFileStorageService` | Lưu ổ đĩa, profile `!aws` (chính là logic của class cũ) |
| `service/S3FileStorageService` + `config/AwsConfig` | Lưu Amazon S3, profile `aws` |
| `service/FileValidation` | Kiểm tra PDF/ảnh dùng chung cho Local và S3 |
| `pom.xml` | Thêm AWS SDK v2 (S3) + `finalName=chuyennghe` |
| `application-aws.yml`, `Procfile`, `.platform/`, `infra/`, `deploy/build-beanstalk-bundle.*` | Triển khai Elastic Beanstalk + RDS PostgreSQL + S3 + Lambda |
| `docs/HUONG-DAN-AWS-*.md`, `README-AWS.md` | Hướng dẫn triển khai |
| `src/test/.../FileStorageServiceTest`, `S3FileStorageServiceTest` | Test cho lớp lưu file mới |

## Thông tin cấu hình chuyển từ bản cũ
- Gmail SMTP: nằm trong `application-local.properties` (gốc dự án, **đã gitignore**) cho chạy local/Eclipse.
- Mật khẩu Gmail **không còn** được viết cứng trong `application.yml` hay các file `*.example` (các file này được commit và đóng vào jar).
- Trên AWS: đặt `MAIL_USERNAME`, `MAIL_PASSWORD` ở Elastic Beanstalk → Environment properties. `VERIFY_MAIL_FROM`... không bắt buộc
  (mặc định lấy theo `MAIL_USERNAME`).

## Việc cần làm trên RDS sau lần chạy đầu (tuỳ chọn, nên làm)
Chạy `sql/aws-postgres-post-init.sql` để tạo 2 unique index có điều kiện mà Hibernate không tự tạo.

## Lưu ý
- **Không** đặt `APP_ENVIRONMENT=production` / profile `production` khi chạy bằng `ddl-auto=update`: `ProductionSafetyGuard`
  sẽ dừng ứng dụng (yêu cầu `JPA_DDL_AUTO=validate`, tắt seed, URL không phải localhost...).
- Chỉ chạy **1 instance** Beanstalk: session và rate limit lưu trong bộ nhớ.
- Chạy local: `--spring.profiles.active=test,demo` (H2 trong bộ nhớ) hoặc để mặc định (H2 file `./data/chuyennghe`).

## Sửa sau lần chạy `mvnw clean test` đầu tiên (13/12/2026)
Bản gốc có 4 test lỗi, **không liên quan lớp AWS** (test lưu file 13/13 đạt):
| Lỗi | Nguyên nhân | Sửa |
|---|---|---|
| `TemplateRouteSmokeTest` (2 test) | `DataSeeder` ghi cứng hạn nộp tháng 10/2026 nên sau ngày đó toàn bộ tin bị `JobExpiryScheduler` đóng ngay lúc khởi động (web trống) | Hạn nộp seed = `LocalDate.now().plusDays(7..27)` |
| `AdminReadServiceTest.candidateHistoryIsScopedToRequestedCandidate` | `Interview.updatedAt` mặc định là `now()`, thứ tự sự kiện chỉ đúng khi chạy trước 5/10/2026 | Test đặt `updatedAt` cố định |
| `InterviewServiceTest.completedInterviewCanKeepPastScheduledTime` | Test cũ chuyển SCHEDULED→COMPLETED trực tiếp, trái quy tắc mới "phải dùng chức năng Xác nhận hoàn thành" | Test bắt đầu từ trạng thái COMPLETED |
Lưu ý: sửa seeder chỉ có tác dụng với database **mới** (RDS lần đầu, hoặc xóa thư mục `data/` khi chạy local).
