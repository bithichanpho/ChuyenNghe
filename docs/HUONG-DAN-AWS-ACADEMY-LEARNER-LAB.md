# Triển khai Chuyện Nghề lên AWS Academy Learner Lab

Đồ án cuối kỳ môn Điện toán đám mây — **đề 11: Nền tảng Web Portal trên Elastic Beanstalk + RDS PostgreSQL**, mở rộng thêm **S3, Lambda, DynamoDB, CloudWatch**.

> Mọi thao tác dưới đây làm trên **AWS Management Console** của Learner Lab, **không cần thẻ tín dụng**, không cần tạo tài khoản AWS thường.
> Tên màn hình/nút của AWS có thể đổi chút theo thời gian; nếu khác, hãy tìm mục có tên gần giống.

## 1. Kiến trúc

```mermaid
flowchart LR
  U[Người dùng] -->|HTTP| ALB[Application Load Balancer]
  subgraph EB[Elastic Beanstalk - chuyennghe-env]
    ALB --> EC2[EC2 t3.small - Spring Boot Java 21]
  end
  EC2 -->|JDBC 5432| RDS[(RDS PostgreSQL)]
  EC2 -->|AWS SDK - LabInstanceProfile| S3[(S3 - CV / avatar)]
  S3 -->|ObjectCreated| L[Lambda cv_upload_audit]
  L --> DDB[(DynamoDB ChuyenNgheUploadAudit)]
  EC2 -.->|log| CW[CloudWatch Logs]
  EC2 -->|SMTP 587| GM[Gmail SMTP]
```

| Dịch vụ | Vai trò | Ghi chú Learner Lab |
|---|---|---|
| Elastic Beanstalk | Chạy ứng dụng, tự tạo EC2 + Load Balancer | Dùng `LabRole` và `LabInstanceProfile` |
| RDS PostgreSQL | Cơ sở dữ liệu | Tắt Enhanced monitoring; **stop** khi không dùng |
| S3 | Lưu CV, ảnh đại diện (bucket private) | App truy cập bằng role của EC2, không có access key |
| Lambda + DynamoDB | Ghi nhật ký mỗi lần có file upload lên S3 | Dùng `LabRole` |
| CloudWatch | Xem log ứng dụng | Có sẵn |

## 2. Chuẩn bị (làm một lần, trên máy của bạn)

1. **Thu hồi mật khẩu Gmail cũ.** File `application-local.properties` trong bản nộp trước chứa mật khẩu ứng dụng Gmail thật. Vào Google Account → Security → 2-Step Verification → **App passwords** → xoá mật khẩu cũ. Bản này đã xoá file đó khỏi `src/main/resources`.
2. **Gmail để gửi email xác minh tài khoản.** Tài khoản Gmail của trường (Google Workspace) thường **bị khoá App Password** bởi quản trị viên. Nếu không tạo được, dùng một Gmail cá nhân có bật xác minh 2 bước để tạo App Password 16 ký tự mới. Nếu không có cách nào, vẫn triển khai được: các tài khoản demo có sẵn (mục 9) đăng nhập không cần email; chỉ chức năng đăng ký mới / quên mật khẩu sẽ không gửi được thư.
3. Cài **JDK 21** và kiểm tra `java -version`. Không cần cài Maven (dự án có `mvnw`).
4. Chạy kiểm thử: `.\mvnw.cmd clean test` (Windows) hoặc `./mvnw clean test`. Nếu có lỗi, sửa trước khi triển khai.
5. Tạo file bundle để upload: 
   - Windows: `powershell -ExecutionPolicy Bypass -File deploy\build-beanstalk-bundle.ps1`
   - Linux/macOS/Git Bash: `./deploy/build-beanstalk-bundle.sh`
   
   Kết quả: **`target/chuyennghe-beanstalk.zip`** chứa `chuyennghe.jar`, `Procfile`, `.platform/nginx/conf.d/proxy.conf`. (Đừng tự nén bằng `Compress-Archive`, bản Windows PowerShell cũ làm hỏng đường dẫn thư mục.)

## 3. Vào Learner Lab

1. Đăng nhập **AWS Academy** bằng email sinh viên (link mời từ giảng viên), mở khoá học → **Modules → AWS Academy Learner Lab**.
2. Bấm **Start Lab**, chờ chấm tròn cạnh chữ **AWS** chuyển **xanh**, rồi bấm **AWS** để mở console. Mỗi phiên có đồng hồ đếm ngược (thường vài giờ); hết giờ chỉ cần Start Lab lại.
3. Theo dõi **credit còn lại** ở trang Learner Lab (mặc định $100).
4. Chọn region **N. Virginia (us-east-1)** ở góc trên phải và **dùng đúng region này cho mọi dịch vụ**. Đừng dùng `ap-southeast-1`: Learner Lab thường chỉ cho `us-east-1` và `us-west-2`.

## 4. Tạo S3 bucket (lưu CV và avatar)

1. Console → **S3 → Create bucket**.
2. Bucket name: duy nhất toàn cầu, ví dụ `chuyennghe-uploads-<mssv>-<số ngẫu nhiên>`. Region `us-east-1`.
3. Giữ **Block all public access = ON**, mặc định mã hoá. **Create bucket**. Ghi nhớ tên bucket.

## 5. Tạo RDS PostgreSQL

1. Console → **RDS → Create database → Standard create → PostgreSQL**.
2. Templates: **Dev/Test** hoặc **Free tier** (nếu có). **Availability: Single-AZ** (không dùng Multi-AZ).
3. DB instance identifier: `chuyennghe-db`. Master username: `postgres`. Chọn **Self managed** và đặt mật khẩu (ghi lại, đừng dùng ký tự `@ / "` để tránh lỗi chuỗi kết nối).
4. Instance configuration: `db.t3.micro` (hoặc `db.t4g.micro`). Storage: 20 GiB, **tắt Storage autoscaling**.
5. Connectivity: VPC mặc định, **Public access = No**, **Create new VPC security group** tên `chuyennghe-rds-sg`.
6. Additional configuration: **Initial database name = `chuyennghe`**. **Tắt** Enhanced monitoring, Performance Insights, và giảm Backup retention xuống 1 ngày (hoặc tắt).
7. **Create database**, chờ trạng thái **Available** (~10 phút). Mở database → tab **Connectivity & security** → ghi lại **Endpoint**, ví dụ `chuyennghe-db.xxxx.us-east-1.rds.amazonaws.com`.

Chuỗi kết nối: `jdbc:postgresql://<ENDPOINT>:5432/chuyennghe`

## 6. Tạo Elastic Beanstalk environment

Console → **Elastic Beanstalk → Create application**.

**Bước 1 – Configure environment**
- Environment tier: **Web server environment**. Application name: `chuyennghe`. Environment name: `chuyennghe-env`.
- Platform: **Java** → Platform branch **Corretto 21 running on 64bit Amazon Linux 2023** (nếu chưa thấy Corretto 21, xem mục 11).
- Application code: **Upload your code** → chọn `target/chuyennghe-beanstalk.zip`. Version label: `v1`.
- Presets: **Custom configuration** (để chọn Load balancer).

**Bước 2 – Service access**
- Service role: **LabRole**.
- EC2 key pair: `vockey` (nếu có, không bắt buộc).
- EC2 instance profile: **LabInstanceProfile**.
  (Đây là điểm quan trọng nhất: Learner Lab không cho tạo IAM role mới, nên luôn dùng hai tên có sẵn này.)

**Bước 3 – Networking**
- VPC: mặc định. **Public IP address: Activated**. Chọn **ít nhất 2 subnet** ở các Availability Zone khác nhau cho cả Load balancer và Instance.
- Database: **bỏ qua** (không tạo DB trong Beanstalk, vì đã có RDS ở mục 5).

**Bước 4 – Instance traffic and scaling**
- Environment type: **Load balanced**. Instances: **Min 1, Max 1**.
  (Phải là 1 máy: ứng dụng giữ phiên đăng nhập trong bộ nhớ và có tác vụ định kỳ.)
- Instance type: **t3.small** (t3.micro dễ thiếu RAM với Spring Boot).
- Load balancer type: **Application Load Balancer**, visibility **Public**, listener cổng 80.
- Process (health check) path: `/`.

**Bước 5 – Monitoring**: Health reporting **Basic**. Tick **Instance log streaming to CloudWatch Logs** nếu có (không bắt buộc).

**Environment properties** (Bước 5 hoặc 6 – Updates, monitoring, and logging → Environment properties) — thêm từng dòng:

| Name | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://<ENDPOINT>:5432/chuyennghe` |
| `DB_USERNAME` | `postgres` |
| `DB_PASSWORD` | mật khẩu RDS |
| `APP_S3_BUCKET` | tên bucket ở mục 4 |
| `AWS_REGION` | `us-east-1` |
| `APP_PUBLIC_BASE_URL` | tạm thời `http://localhost:5000` (cập nhật ở mục 8) |
| `MAIL_USERNAME` | Gmail dùng để gửi |
| `MAIL_PASSWORD` | App Password 16 ký tự (viết liền, không dấu cách) |
| `VERIFY_MAIL_FROM` | cùng giá trị `MAIL_USERNAME` |

Bấm **Submit**. Lần tạo đầu mất 5–10 phút. Environment có thể báo đỏ/Degraded vì chưa cho phép kết nối RDS, làm tiếp mục 7.

## 7. Cho Beanstalk kết nối vào RDS (Security Group)

1. **EC2 → Instances**: chọn máy do Beanstalk tạo (tên `chuyennghe-env`), tab **Security** → ghi lại **Security group ID** của máy (dạng `sg-0abc...`, tên có chữ `AWSEBSecurityGroup`).
2. **EC2 → Security Groups** → chọn `chuyennghe-rds-sg` → **Edit inbound rules → Add rule**:
   - Type: **PostgreSQL** (port 5432)
   - Source: **Custom** → chọn Security group của máy EC2 ở bước 1.
   - **Save rules**.
3. Quay lại Beanstalk → **Actions → Restart app server(s)**. Chờ Health chuyển **Ok** (xanh).

## 8. Cập nhật URL công khai

1. Ở trang environment, copy **Domain** dạng `chuyennghe-env.xxxx.us-east-1.elasticbeanstalk.com`.
2. **Configuration → Updates, monitoring, and logging → Edit → Environment properties**: sửa `APP_PUBLIC_BASE_URL` = `http://<domain-vừa-copy>` (có `http://`, không có dấu `/` cuối) → **Apply**.
   (Giá trị này được dùng trong link xác minh email.)

## 9. Kiểm tra sau khi triển khai (chụp ảnh cho báo cáo)

Dữ liệu mẫu được tự tạo ở lần chạy đầu (`CHUYENNGHE_SEED` mặc định bật):

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Quản trị | `admin@chuyennghe.vn` | `Admin@12345` |
| Ứng viên | `minhanh@example.com` | `12345678` |
| Nhà tuyển dụng | `hr@songcai.example.com` | `12345678` |

| # | Kiểm tra | Kết quả mong đợi |
|---|---|---|
| 1 | Mở `http://<domain>` | Trang chủ Chuyện Nghề |
| 2 | Đăng nhập ứng viên → Hồ sơ → tải **CV PDF ≤ 5 MB** | Thông báo thành công; **S3 → bucket → thư mục `cv/`** có file `<uuid>.pdf` |
| 3 | Bấm tải lại CV | Tải được file |
| 4 | Đổi ảnh đại diện (JPG/PNG ≤ 2 MB) | Thấy ảnh; có file trong `avatars/` |
| 5 | Ứng tuyển một tin | Có file trong `application-cv/` |
| 6 | RDS | Tab **Monitoring** có kết nối; bảng được tạo |
| 7 | CloudWatch / **Beanstalk → Logs → Request logs → Last 100 lines** | Thấy log khởi động Spring Boot |
| 8 | (Mục 10) DynamoDB → Explore items | Có bản ghi cho mỗi file upload |

Nếu upload CV báo lỗi 413: kiểm tra file `proxy.conf` có nằm trong zip (mục 2.5).

## 10. Phần mở rộng: S3 → Lambda → DynamoDB

**10.1 DynamoDB**
- **DynamoDB → Tables → Create table**: Table name `ChuyenNgheUploadAudit`, Partition key `objectKey` (String), **Sort key `uploadedAt` (String)**, Table settings **Default** hoặc Capacity mode **On-demand**. Create.

**10.2 Lambda**
- **Lambda → Create function → Author from scratch**: Name `cv-upload-audit`, Runtime **Python 3.12** (hoặc mới hơn).
- **Change default execution role → Use an existing role → `LabRole`**. Create function.
- Tab **Code**: dán nội dung file `infra/lambda/cv_upload_audit.py` vào `lambda_function.py`, đổi Handler (Runtime settings) thành `lambda_function.lambda_handler` (mặc định đã đúng nếu bạn dán vào `lambda_function.py`). **Deploy**.
- Tab **Configuration → Environment variables** (tuỳ chọn): `TABLE_NAME = ChuyenNgheUploadAudit`.

**10.3 Gắn trigger S3**
- Trong Lambda → **Add trigger → S3**: Bucket = bucket ở mục 4; Event types **All object create events**; Prefix `cv/`; tick xác nhận cảnh báo đệ quy → **Add**.
  (Nếu thêm trigger ở đây báo thiếu quyền, vào S3 → bucket → **Properties → Event notifications → Create event notification** và chọn đích là Lambda `cv-upload-audit`.)

**10.4 Thử nghiệm**
- Upload một CV trên website → **DynamoDB → Tables → ChuyenNgheUploadAudit → Explore table items** → thấy bản ghi (`objectKey`, `sizeBytes`, `uploadedAt`).
- Nếu không có: **Lambda → Monitor → View CloudWatch logs** xem lỗi.

## 11. Xử lý sự cố thường gặp

| Triệu chứng | Nguyên nhân / cách xử lý |
|---|---|
| Không thấy **Corretto 21** trong danh sách nền tảng | Đổi `<java.version>` trong `pom.xml` thành `17`, chọn **Corretto 17**, build lại bundle. (Chưa kiểm chứng toàn bộ mã nguồn trên Java 17 — chạy `mvnw test` trước.) |
| Tạo environment báo lỗi về role / instance profile | Chọn đúng **Service role = LabRole**, **Instance profile = LabInstanceProfile**; nếu lỗi tạo role lần đầu thì thử lại. |
| Health **Severe/Degraded**, 502 Bad Gateway | Xem **Logs → Request logs → Full logs**: tìm `web.stdout.log`. Thường do sai `DB_URL`/mật khẩu hoặc chưa mở Security Group (mục 7). |
| `Connection timed out` tới RDS | Thiếu rule inbound 5432 từ SG của EC2 (mục 7); hoặc RDS và EC2 khác VPC. |
| `Unable to locate credentials` / `AccessDenied` khi upload CV | Instance profile chưa phải `LabInstanceProfile`; hoặc tên bucket/ region sai (`APP_S3_BUCKET`, `AWS_REGION`). |
| Link xác minh email trỏ về `localhost` | Chưa cập nhật `APP_PUBLIC_BASE_URL` (mục 8). |
| Không gửi được email | App Password sai hoặc tài khoản trường khoá App Password. Dùng tài khoản demo có sẵn. |
| Hết phiên Lab, website không vào được | Start Lab lại, kiểm tra RDS đã **Available** (nếu đã stop thì Start), rồi Beanstalk → **Restart app server(s)**. |

## 12. Tiết kiệm credit và dọn dẹp

- Khi không dùng hằng ngày: **RDS → Actions → Stop temporarily**. (RDS tự bật lại sau 7 ngày.)
- Load Balancer và EC2 tính tiền theo giờ; khi không demo có thể **Beanstalk → Actions → Terminate environment** (tạo lại bằng cách upload lại zip; dữ liệu nằm ở RDS/S3 nên vẫn còn).
- Nộp bài xong: **Terminate environment**, xoá RDS (bỏ chọn tạo final snapshot nếu không cần), xoá bucket S3 (**Empty** trước rồi **Delete**), xoá Lambda và bảng DynamoDB.

## 13. Gợi ý nội dung báo cáo

1. Mục tiêu, bài toán, vì sao chọn đưa Chuyện Nghề lên đám mây.
2. Kiến trúc (hình ở mục 1) và bảng dịch vụ.
3. Thay đổi trong mã nguồn: tách `FileStorageService` thành interface; `LocalFileStorageService` (chạy máy cá nhân) và `S3FileStorageService` (profile `aws`); `application-aws.yml`; `Procfile`; cấu hình nginx cho upload 5 MB.
4. Các bước triển khai kèm ảnh chụp (mục 3–8).
5. Kiểm thử (mục 9) và phần mở rộng (mục 10).
6. Bảo mật: bucket private; không có access key trong mã (dùng IAM role); RDS không public, chỉ nhận kết nối từ Security Group của ứng dụng; không đưa mật khẩu vào mã nguồn mà dùng Environment properties.
7. Chi phí và giới hạn của Learner Lab (không tạo được IAM role, region giới hạn, hết phiên).
8. Hướng phát triển: HTTPS bằng ACM + tên miền, Multi-AZ RDS, Auto Scaling nhiều máy kèm Spring Session + ElastiCache, CloudFront, SES thay Gmail, Cognito đăng nhập Google.
