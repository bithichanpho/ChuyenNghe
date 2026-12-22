# Chuyện Nghề trên AWS (Elastic Beanstalk + RDS PostgreSQL + S3)

Hướng dẫn đầy đủ từng bước:
- **Tài khoản AWS cá nhân (Free plan): `docs/HUONG-DAN-AWS-CA-NHAN.md`**
- AWS Academy Learner Lab (nếu sau này được cấp): `docs/HUONG-DAN-AWS-ACADEMY-LEARNER-LAB.md`

Tóm tắt:
1. Thu hồi mật khẩu Gmail cũ → `mvnw clean test`.
2. `deploy\build-beanstalk-bundle.ps1` (hoặc `.sh`) → `target/chuyennghe-beanstalk.zip`.
3. Tạo S3 bucket → IAM role cho EC2 → RDS PostgreSQL → Elastic Beanstalk (Corretto 21) → mở Security Group 5432.
4. Mở rộng: S3 → Lambda (`infra/lambda/cv_upload_audit.py`) → DynamoDB.

Chạy máy cá nhân vẫn như cũ (`mvnw spring-boot:run`): mọi thứ của AWS nằm sau Spring profile `aws`.
