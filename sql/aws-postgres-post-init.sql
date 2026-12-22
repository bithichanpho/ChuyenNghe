-- Chạy MỘT LẦN trên RDS PostgreSQL sau khi ứng dụng đã khởi động lần đầu (Hibernate đã tạo bảng).
-- Hibernate ddl-auto=update KHÔNG tạo được hai unique index có điều kiện (partial index) dưới đây;
-- chúng chặn trùng dữ liệu khi có nhiều request đồng thời. Nội dung lấy từ sql/migrations/postgresql (V11, V15).
-- Có thể chạy lại nhiều lần.

-- V11: một ứng viên chỉ có một đơn "đang hoạt động" cho mỗi tin tuyển dụng (cho phép nộp lại sau khi bị từ chối/rút).
DROP INDEX IF EXISTS uk_applications_job_candidate;
DROP INDEX IF EXISTS uk_applications_job_candidate_active;
CREATE UNIQUE INDEX uk_applications_job_candidate_active
    ON applications(job_id, candidate_id)
    WHERE status IN ('SUBMITTED', 'SCREENING', 'INTERVIEW', 'OFFER');

-- V15: một owner chỉ sở hữu một công ty; nhiều công ty chưa có owner vẫn hợp lệ.
CREATE UNIQUE INDEX IF NOT EXISTS UX_companies_owner_id
    ON companies(owner_id) WHERE owner_id IS NOT NULL;
