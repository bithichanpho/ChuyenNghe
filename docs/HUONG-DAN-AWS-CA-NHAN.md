# Triển khai Chuyện Nghề lên tài khoản AWS cá nhân (Free plan)

Đồ án cuối kỳ môn Điện toán đám mây — **đề 11: Web Portal trên Elastic Beanstalk + RDS PostgreSQL**, mở rộng **S3, Lambda, DynamoDB, CloudWatch**.

> Khác với Learner Lab: tài khoản cá nhân **không có** `LabRole`/`LabInstanceProfile`. Bạn tự tạo IAM role (mục 5) và phải tự theo dõi chi phí (mục 3).
> Tên màn hình/nút của AWS có thể đổi chút theo thời gian; nếu khác, hãy tìm mục có tên gần giống.

## 1. Kiến trúc

```mermaid
flowchart LR
  U[Người dùng] -->|HTTP| ALB[Application Load Balancer]
  subgraph EB[Elastic Beanstalk - chuyennghe-env]
    ALB --> EC2[EC2 t3.small - Spring Boot Java 21]
  end
  EC2 -->|JDBC 5432| RDS[(RDS PostgreSQL)]
  EC2 -->|AWS SDK - IAM instance profile| S3[(S3 - CV / avatar)]
  S3 -->|ObjectCreated| L[Lambda cv-upload-audit]
  L --> DDB[(DynamoDB ChuyenNgheUploadAudit)]
  EC2 -.->|log| CW[CloudWatch Logs]
  EC2 -->|SMTP 587| GM[Gmail SMTP]
```

## 2. Chuẩn bị trên máy của bạn

1. **Thu hồi mật khẩu Gmail cũ** (Google Account → Security → App passwords → xoá). Bản này đã xoá file chứa mật khẩu khỏi `src/main/resources`.
2. Gmail gửi email xác minh: dùng Gmail cá nhân có bật xác minh 2 bước để tạo **App Password** 16 ký tự mới. (Gmail của trường thường bị khoá App Password. Nếu không có, vẫn dùng được tài khoản demo ở mục 9; chỉ đăng ký mới/quên mật khẩu không gửi được thư.)
3. Cài **JDK 21**, kiểm tra `java -version`.
4. Chạy kiểm thử: `.\mvnw.cmd clean test`. Có lỗi thì sửa trước khi triển khai.
5. Tạo bundle:
   - Windows: `powershell -ExecutionPolicy Bypass -File deploy\build-beanstalk-bundle.ps1`
   - Linux/macOS/Git Bash: `./deploy/build-beanstalk-bundle.sh`

   Kết quả: **`target/chuyennghe-beanstalk.zip`** (chứa `chuyennghe.jar`, `Procfile`, `.platform/nginx/conf.d/proxy.conf`).

## 3. Bảo vệ tài khoản và credit (làm trước tiên)

- Tài khoản của bạn đang ở **Free plan** với $100 credit. Gói Free **không phát sinh phí vượt credit**: hết credit hoặc hết hạn thì mất quyền truy cập dịch vụ (và tài khoản bị đóng sau khi hết hạn gói), không bị trừ tiền. **Không bấm "Upgrade plan"** nếu chưa cần: nâng lên Paid plan là bắt đầu có thể bị tính tiền sau khi hết credit.
- Bật **MFA** cho tài khoản root (Account menu → Security credentials → Multi-factor authentication). Không tạo access key cho root.
- Tạo **Budget cảnh báo**: Billing and Cost Management → **Budgets → Create budget → Zero spend budget** (hoặc Monthly cost budget 5 USD) và nhập email nhận cảnh báo.
- Chọn **một region cố định** ở góc trên phải cho mọi dịch vụ. Hướng dẫn này dùng **Asia Pacific (Singapore) `ap-southeast-1`** (gần Việt Nam). Nếu bạn đã quen với Sydney `ap-southeast-2` thì dùng đó cũng được, **miễn là tất cả dịch vụ cùng region** và đặt `AWS_REGION` đúng.
- Chi phí chạy liên tục (ước lượng thô, hãy kiểm tra bằng AWS Pricing Calculator): EC2 t3.small + RDS t3.micro + ALB + địa chỉ IPv4 công khai có thể cỡ 40–60 USD/tháng, tức $100 credit đủ khoảng 1–2 tháng nếu để chạy 24/7. **Vì vậy chỉ bật khi cần demo/chụp ảnh, rồi tắt (mục 12).**

## 4. Tạo S3 bucket

1. **S3 → Create bucket**. Tên duy nhất toàn cầu, ví dụ `chuyennghe-uploads-<mssv>-<số ngẫu nhiên>`. Region `ap-southeast-1`.
2. Giữ **Block all public access = ON**. **Create bucket**. Ghi nhớ tên bucket.

## 5. Tạo IAM role

**5.1 Role cho máy EC2 của Beanstalk (bắt buộc)** — cho ứng dụng đọc/ghi S3 và Beanstalk quản lý máy:
1. **IAM → Roles → Create role** → Trusted entity type **AWS service** → Use case **EC2** → Next.
2. Gắn các policy: `AWSElasticBeanstalkWebTier`, `AWSElasticBeanstalkWorkerTier`. Next.
3. Role name: `chuyennghe-eb-ec2-role` → **Create role**.
4. Mở role vừa tạo → **Add permissions → Create inline policy → JSON**, dán (thay `TEN-BUCKET`):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
      "Resource": "arn:aws:s3:::TEN-BUCKET/*"
    },
    {
      "Effect": "Allow",
      "Action": "s3:ListBucket",
      "Resource": "arn:aws:s3:::TEN-BUCKET"
    }
  ]
}
```
   Đặt tên policy `chuyennghe-s3-access` → Create policy.

**5.2 Service role của Beanstalk**: khi tạo environment (mục 7), ở bước Service access chọn **Create and use new service role** (nếu có). Nếu console không cho, tạo thủ công: IAM → Create role → AWS service → use case **Elastic Beanstalk** → **Elastic Beanstalk – Environment**, tên `aws-elasticbeanstalk-service-role`.

## 6. Tạo RDS PostgreSQL

1. **RDS → Create database → Standard create → PostgreSQL**.
2. Templates: **Free tier** (nếu có) hoặc **Dev/Test**. **Availability: Single-AZ**.
3. DB instance identifier `chuyennghe-db`; Master username `postgres`; **Self managed** password (ghi lại; tránh ký tự `@ / "`).
4. Instance: `db.t3.micro` (hoặc `db.t4g.micro`). Storage 20 GiB, **tắt Storage autoscaling**.
5. Connectivity: VPC mặc định, **Public access = No**, **Create new VPC security group** tên `chuyennghe-rds-sg`.
6. Additional configuration: **Initial database name = `chuyennghe`**; tắt Enhanced monitoring/Performance Insights; Backup retention 1 ngày.
7. **Create database**, chờ **Available** (~10 phút). Ghi **Endpoint**. Chuỗi kết nối: `jdbc:postgresql://<ENDPOINT>:5432/chuyennghe`

## 7. Tạo Elastic Beanstalk environment

**Elastic Beanstalk → Create application**.

**Bước 1 – Configure environment**: Web server environment; Application name `chuyennghe`; Environment name `chuyennghe-env`; Platform **Java**, branch **Corretto 21 running on 64bit Amazon Linux 2023** (nếu chưa có Corretto 21, xem mục 11); Application code → **Upload your code** → `target/chuyennghe-beanstalk.zip` (Version label `v1`); Presets **Custom configuration**.

**Bước 2 – Service access**: Service role: theo mục 5.2. **EC2 instance profile: `chuyennghe-eb-ec2-role`**. Key pair: không bắt buộc.

**Bước 3 – Networking**: VPC mặc định; **Public IP address: Activated**; chọn **ít nhất 2 subnet** ở 2 AZ khác nhau. **Bỏ qua Database** (đã có RDS).

**Bước 4 – Instance traffic and scaling**:
- Environment type: **Load balanced**, Instances **Min 1, Max 1** (ứng dụng giữ phiên đăng nhập trong bộ nhớ nên chỉ chạy một máy).
- Instance type: **t3.small**.
- Load balancer: **Application Load Balancer**, Public, listener cổng 80; health check path `/`.
- **Nếu tạo Load Balancer báo lỗi** kiểu "This AWS account currently does not support creating load balancers" (gặp ở một số tài khoản mới), tạm chọn Environment type **Single instance** (không có ALB, rẻ hơn) và triển khai bình thường; ghi chú vào báo cáo.

**Bước 5 – Monitoring**: Health reporting **Basic**; có thể bật **Instance log streaming to CloudWatch Logs**.

**Environment properties** (thêm từng dòng):

| Name | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://<ENDPOINT>:5432/chuyennghe` |
| `DB_USERNAME` | `postgres` |
| `DB_PASSWORD` | mật khẩu RDS |
| `APP_S3_BUCKET` | tên bucket mục 4 |
| `AWS_REGION` | `ap-southeast-1` (hoặc region bạn dùng) |
| `APP_PUBLIC_BASE_URL` | tạm `http://localhost:5000` (cập nhật ở mục 8) |
| `MAIL_USERNAME` | Gmail dùng để gửi |
| `MAIL_PASSWORD` | App Password 16 ký tự (viết liền) |
| `VERIFY_MAIL_FROM` | cùng giá trị `MAIL_USERNAME` |

**Submit**. Lần đầu mất 5–10 phút. Environment có thể báo đỏ vì chưa mở kết nối RDS: làm tiếp bước dưới.

**Cho Beanstalk kết nối vào RDS (Security Group)**
1. **EC2 → Instances**: chọn máy của `chuyennghe-env` → tab **Security** → ghi **Security group ID** (`sg-...`, tên có `AWSEBSecurityGroup`).
2. **EC2 → Security Groups** → `chuyennghe-rds-sg` → **Edit inbound rules → Add rule**: Type **PostgreSQL** (5432), Source **Custom** = SG của máy EC2 → **Save rules**.
3. Beanstalk → **Actions → Restart app server(s)**; chờ Health **Ok**.

## 8. Cập nhật URL công khai

Copy **Domain** của environment (`chuyennghe-env.xxxx.ap-southeast-1.elasticbeanstalk.com`) → **Configuration → Updates, monitoring, and logging → Edit → Environment properties** → sửa `APP_PUBLIC_BASE_URL` = `http://<domain>` (có `http://`, không có `/` cuối) → **Apply**.

## 9. Kiểm tra (chụp ảnh cho báo cáo)

Dữ liệu mẫu tự tạo ở lần chạy đầu:

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Quản trị | `admin@chuyennghe.vn` | `Admin@12345` |
| Ứng viên | `minhanh@example.com` | `12345678` |
| Nhà tuyển dụng | `hr@songcai.example.com` | `12345678` |

| # | Kiểm tra | Kết quả mong đợi |
|---|---|---|
| 1 | Mở `http://<domain>` | Trang chủ Chuyện Nghề |
| 2 | Ứng viên → Hồ sơ → tải **CV PDF ≤ 5 MB** | Thành công; **S3 → bucket → `cv/`** có file `<uuid>.pdf` |
| 3 | Tải lại CV | Tải được |
| 4 | Đổi ảnh đại diện (JPG/PNG ≤ 2 MB) | Có file trong `avatars/` |
| 5 | Ứng tuyển một tin | Có file trong `application-cv/` |
| 6 | **Beanstalk → Logs → Request logs → Last 100 lines** hoặc CloudWatch Logs | Thấy log khởi động Spring Boot |
| 7 | (Mục 10) DynamoDB → Explore items | Có bản ghi cho mỗi file upload |

Upload CV lỗi 413: kiểm tra `proxy.conf` có trong zip.

## 10. Phần mở rộng: S3 → Lambda → DynamoDB

**10.1 DynamoDB**: **Create table** `ChuyenNgheUploadAudit`, Partition key `objectKey` (String), **Sort key `uploadedAt` (String)**, capacity **On-demand**.

**10.2 Lambda**: **Create function → Author from scratch**: `cv-upload-audit`, Runtime **Python 3.12** (hoặc mới hơn), Execution role **Create a new role with basic Lambda permissions**. Tab **Code**: dán nội dung `infra/lambda/cv_upload_audit.py` vào `lambda_function.py` → **Deploy**. Cấp quyền ghi bảng: **IAM → Roles → (role của Lambda) → Add permissions → Create inline policy → JSON** (thay `REGION` và `ACCOUNT_ID`):

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Action": "dynamodb:PutItem",
    "Resource": "arn:aws:dynamodb:REGION:ACCOUNT_ID:table/ChuyenNgheUploadAudit"
  }]
}
```

**10.3 Trigger S3**: Lambda → **Add trigger → S3** → bucket mục 4, Event types **All object create events**, Prefix `cv/` → Add.

**10.4 Thử**: upload CV trên web → DynamoDB → **Explore table items** thấy bản ghi. Không có thì xem **Lambda → Monitor → View CloudWatch logs**.

## 11. Xử lý sự cố

| Triệu chứng | Cách xử lý |
|---|---|
| Không thấy **Corretto 21** | Đổi `<java.version>` trong `pom.xml` thành `17`, chọn **Corretto 17**, build lại. (Chưa kiểm chứng toàn bộ mã nguồn trên Java 17: chạy `mvnw test` trước.) |
| Console báo dịch vụ cần nâng lên Paid plan | Không nâng vội. Kiểm tra dịch vụ nào bị chặn; nếu là phần mở rộng thì bỏ qua phần đó. |
| Lỗi tạo Load Balancer ("does not support creating load balancers") | Dùng **Single instance** (mục 7 bước 4). |
| Tạo environment lỗi về role/instance profile | Kiểm tra `chuyennghe-eb-ec2-role` đã có policy `AWSElasticBeanstalkWebTier`; chọn đúng instance profile ở Service access. |
| Health Severe/Degraded, 502 | **Logs → Full logs** → `web.stdout.log`. Thường sai `DB_URL`/mật khẩu hoặc chưa mở Security Group (mục 7). |
| `Connection timed out` tới RDS | Thiếu rule 5432 từ SG của EC2; hoặc khác VPC. |
| `AccessDenied` khi upload CV | Thiếu inline policy S3 (mục 5.1) hoặc sai `APP_S3_BUCKET`/`AWS_REGION`. |
| Link xác minh email về `localhost` | Chưa cập nhật `APP_PUBLIC_BASE_URL` (mục 8). |
| Không gửi được email | App Password sai/bị khoá. Dùng tài khoản demo có sẵn. |

## 12. Tiết kiệm credit và dọn dẹp

- Không dùng hằng ngày: **RDS → Actions → Stop temporarily** (RDS tự bật lại sau 7 ngày). 
- **Terminate environment** khi không demo: dừng EC2 và ALB (tạo lại bằng cách upload lại zip; dữ liệu nằm ở RDS/S3).
- Nộp bài xong: Terminate environment; xoá RDS (bỏ final snapshot nếu không cần); S3 **Empty** rồi **Delete** bucket; xoá Lambda, DynamoDB, các IAM role đã tạo. Kiểm tra **Billing → Bills** và **Cost Explorer** để chắc không còn tài nguyên chạy.
- Theo dõi **Credits remaining** ở trang Console Home (khung "Cost and usage").

## 13. Gợi ý nội dung báo cáo

1. Mục tiêu, bài toán, lý do đưa Chuyện Nghề lên đám mây.
2. Kiến trúc (mục 1) và bảng dịch vụ.
3. Thay đổi mã nguồn: `FileStorageService` thành interface; `LocalFileStorageService` (máy cá nhân) và `S3FileStorageService` (profile `aws`); `application-aws.yml`; `Procfile`; nginx cho upload 5 MB.
4. Các bước triển khai kèm ảnh chụp (mục 4–8).
5. Kiểm thử (mục 9) và phần mở rộng (mục 10).
6. Bảo mật: bucket private; không có access key trong mã (IAM role); RDS không public, chỉ nhận kết nối từ Security Group của ứng dụng; bí mật nằm trong Environment properties; IAM quyền tối thiểu; MFA cho root.
7. Chi phí: Free plan, credit, Budget, cách dọn tài nguyên.
8. Hướng phát triển: HTTPS bằng ACM + tên miền, Multi-AZ RDS, nhiều máy kèm Spring Session + ElastiCache, CloudFront, SES thay Gmail, Cognito đăng nhập Google, hạ tầng dạng mã (CloudFormation/ECS).
