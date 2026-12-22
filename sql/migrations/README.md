# Database migrations

`sql/mssql-tao-database.sql` chỉ tạo database SQL Server. Schema mới được Hibernate tạo/cập nhật trong dev.

Thư mục `sql/migrations/` chứa migration history dành cho **database hiện hữu**. Đây là lịch sử nâng cấp schema, không phải code nghiệp vụ chạy mỗi request.

## SQL Server

Thứ tự lịch sử:

1. V4
2. V5/V6 existing DB fix
3. V7
4. V8
5. V9.1
6. V9.2
7. V9.3
8. V9.4
9. V9 interview notification
10. V9 password/profile
11. V9.6 status history
12. V9.7 interviewer user
13. V9.8 interview conflict + scorecard round
14. V10 final hardening
15. V11 reapply
16. V12 interview lifecycle
17. V13 security/history/concurrency
18. V14 legal consent
19. V15 company owner unique (SQL Server đã có equivalent từ V7/V9.2)
20. V16 interview response + immutable audit company context

Không chạy tất cả file một cách mù quáng trên database đã ở version cao hơn. Kiểm tra schema hiện tại và chọn migration còn thiếu.

V13 thêm `users.security_version`, snapshot lịch sử vào `applications`, khóa unique scorecard theo interview/evaluator và `companies.normalized_name`. Chạy các truy vấn precheck ở đầu file trước; nếu có duplicate, dừng để quản trị viên hợp nhất dữ liệu thủ công. Không xóa bản ghi để né unique constraint. Token xác minh/reset cũ đang pending được xem là không còn tin cậy sau khi đổi cơ chế hash; người dùng cần yêu cầu link mới.

Canonical company key trong Java là NFKC, trim, co mọi whitespace và lowercase. V13 co whitespace/casing tương đương cho dữ liệu thông thường mà không sửa `companies.name`. Ba engine không có cùng một hàm NFKC portable; trước khi chạy V13, quản trị viên phải kiểm tra và sửa thủ công tên chứa ký tự Unicode compatibility (full-width, ligature...) nếu có. Các lần ghi sau migration luôn đi qua canonicalizer Java.

V14 bổ sung ba cột nullable trên `users` để ghi nhận lần chấp thuận điều khoản/chính sách của tài khoản đăng ký mới. Các tài khoản cũ giữ `NULL`, không được suy diễn là đã chấp thuận.

## MySQL / PostgreSQL

Chạy migration theo số version của từng engine và kết thúc ở V16. MySQL V13 cần MySQL 8 (`REGEXP_REPLACE`).

V15 thêm unique index cho `companies.owner_id` khác `NULL`, sau precheck không có owner trùng. Migration không tự xoá hay hợp nhất dữ liệu. SQL Server giữ index filtered `UX_companies_owner_id` đã có từ V7 và được chuẩn hoá lại ở V9.2.

V16 thêm loại phản hồi lịch phỏng vấn để timeline không suy diễn từ trạng thái hiện tại, đồng thời lưu `company_context_id` trực tiếp trên audit log để lịch sử membership không đổi khi người dùng chuyển công ty.

## Database production mới

Project chưa tích hợp Flyway/Liquibase và lịch sử cũ không phải baseline hoàn chỉnh đa engine. Quy trình bootstrap an toàn hiện tại là: tạo database staging trống bằng đúng phiên bản ứng dụng với `APP_ENVIRONMENT=development`, seed tắt và `ddl-auto=update`; chạy test/smoke; xuất **schema-only** bằng công cụ của engine; review script, áp dụng script lên database production trống; chạy migration còn thiếu đến V16; cuối cùng khởi động production với `APP_ENVIRONMENT=production` và `JPA_DDL_AUTO=validate`. Không trỏ bước bootstrap Hibernate vào database production đang phục vụ traffic và không xuất dữ liệu local.
