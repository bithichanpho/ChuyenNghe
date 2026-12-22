# UML Report Map — đề xuất cho báo cáo CNPM

Các con số dưới đây là cách **gom chức năng thành diagram**, không phải số lượng class hay endpoint.

## Use Case

Đề xuất 6 Use Case Diagram:

1. System Overview / Actors
2. Public + Authentication
3. Candidate
4. Employer Recruitment / ATS
5. Company / Team / Analytics
6. Admin + Automation

## Sequence / Collaboration

Chọn 18 workflow nghiệp vụ chính:

1. Register + Email Verification
2. Login + Authorization
3. Forgot Password + Reset
4. Candidate Profile + CV
5. Search + View + Apply
6. Reapply
7. Create Job + Admin Approval/Reject
8. Screening
9. Schedule Interview
10. Candidate Interview Response / Reschedule
11. Employer Reschedule Decision
12. Interview Reminder + NO_SHOW
13. Scorecard
14. Offer Decision + Capacity Warning
15. Offer Response + Headcount
16. Close/Force-Close Job + Cascade Pipeline
17. Company/Team/Ownership Transfer
18. Candidate Lock + Pipeline Notification

Mỗi workflow có thể dùng một Sequence Diagram và một Collaboration/Communication Diagram tương ứng.

## Tổng đề xuất

- 6 Use Case Diagram
- 18 Sequence Diagram
- 18 Collaboration Diagram
- 1 Class Diagram
- 1 ERD

Tổng: **44 diagram chính**.

Nếu giảng viên bắt buộc 1 Use Case = 1 Sequence = 1 Collaboration thì mới mở rộng thành bộ diagram theo từng UC nhỏ.
