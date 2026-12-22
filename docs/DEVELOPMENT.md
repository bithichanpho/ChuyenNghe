# Development Guide

## Chạy local

```powershell
.\mvnw.cmd spring-boot:run
```

Mặc định chạy H2 file trong `./data/` và seed dữ liệu demo khi database trống.

## SQL Server

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=mssql"
```

Tạo database trước bằng `sql/mssql-tao-database.sql`.

## Cấu hình local

Application có thể nạp `./application-local.properties` từ thư mục gốc project.
Không commit file này. Dùng `application-local.properties.example` làm mẫu.

## Kiểm thử

```powershell
.\mvnw.cmd clean test
```

Test profile (`application-test.yml`) dùng H2 in-memory, seed tắt và storage chuyển sang `target/test-uploads`.

## Khi sửa database hiện hữu

- Fresh DB: để JPA `ddl-auto=update` tạo schema.
- Existing DB: xem `sql/migrations/README.md` và chạy migration phù hợp theo engine.
- Không chạy các migration seed/repair lịch sử ngoài hướng dẫn hiện hành.

## IDE

Dự án không commit metadata riêng của Eclipse/STS/IntelliJ. Import project bằng Maven sẽ tự tạo metadata cần thiết.

## Storage runtime

`data/`, `uploads/` và log là dữ liệu runtime, không thuộc source control.

## Quy tắc trước khi commit

1. `mvnw clean test` pass.
2. Không commit `application-local.properties`.
3. Không commit database file hoặc file upload.
4. Không thêm bản copy `.txt` của class Java.
5. Không tạo thêm tài liệu phiên bản riêng nếu rule đã được cập nhật trong `docs/BUSINESS-RULES.md` và `CHANGELOG.md`.
