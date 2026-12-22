# BUSINESS RULES — Chuyện Nghề (Current)

Đây là bộ quy tắc nghiệp vụ hiện hành. Các rule cũ theo từng phiên bản không được dùng để đặc tả phiên bản này.

## 1. Tài khoản

- Email duy nhất, chuẩn hóa lowercase.
- Role hệ thống: `CANDIDATE`, `EMPLOYER`, `ADMIN`.
- Employer mới đăng ký ở `PENDING_VERIFICATION`; chỉ tài khoản đủ điều kiện mới được tuyển dụng.
- Account `LOCKED` bị vô hiệu hóa từ request tiếp theo; unlock khôi phục trạng thái trước khi lock.
- Lock Candidate kết thúc các Application đang mở (`SUBMITTED`, `SCREENING`, `INTERVIEW`, `OFFER`), hủy Offer `PENDING`, hủy Interview `SCHEDULED/CONFIRMED`, đồng thời báo người phụ trách tuyển dụng/interviewer. Application terminal không đổi.

## 2. Company và team

- Company name là duy nhất.
- Company mới tạo mặc định chưa verified; chỉ Company verified mới public.
- Employer có thể tạo Company hoặc xin tham gia Company có sẵn.
- `OWNER` quản lý Company/member; `RECRUITER` xử lý tuyển dụng; `INTERVIEWER` chỉ làm việc trong phạm vi Interview được phân công.
- Khi remove/lock/demotion người phụ trách, Job phải được chuyển cho OWNER/RECRUITER hợp lệ trước.
- Khi OWNER bị lock, chỉ Recruiter active mới được nhận ownership tự động.
- Interview tương lai của interviewer bị mất quyền được reassign nếu có người phù hợp và không conflict; nếu không thì hủy và báo Candidate.

## 3. Job lifecycle

```text
PENDING_APPROVAL → ACTIVE → EXPIRED
PENDING_APPROVAL → REJECTED
ACTIVE → PENDING_APPROVAL / EXPIRED / CLOSED
REJECTED / EXPIRED / CLOSED → PENDING_APPROVAL / CLOSED
```

- Job mới luôn `PENDING_APPROVAL`.
- Admin chỉ approve/reject Job `PENDING_APPROVAL`.
- Approve yêu cầu Employer active, Company verified và deadline chưa qua.
- Material edit của Job active đưa Job về `PENDING_APPROVAL`.
- Minor edit không làm mất `ACTIVE`.
- Job có Application không hard delete; chuyển `CLOSED` để giữ lịch sử.
- Employer có thể chủ động đóng Job ở `PENDING_APPROVAL`, `ACTIVE`, `EXPIRED`, `REJECTED`.
- `EXPIRED` do deadline **không cắt pipeline hiện hữu**.
- Admin reject bản sửa (`PENDING_APPROVAL → REJECTED`) **không cắt pipeline hiện hữu**; chỉ ngừng nhận hồ sơ mới.
- `CLOSE`, `FORCE_CLOSE` hoặc delete-có-application kết thúc Application chưa terminal, hủy Offer `PENDING`, hủy Interview `SCHEDULED/CONFIRMED`.
- Public Job phải là `ACTIVE`, Company verified, Employer active/email verified và chưa quá deadline. Deadline chỉ chặn Application mới.

## 4. Application và Reapply

### Trạng thái

```text
SUBMITTED → SCREENING → INTERVIEW → OFFER → ACCEPTED
     └───────────────→ REJECTED / WITHDRAWN
```

- Chỉ Candidate được Apply.
- Application mới yêu cầu Job `ACTIVE` và deadline chưa qua.
- `WEB_PROFILE` yêu cầu profile đạt 100%; `UPLOADED_CV` không bắt buộc.
- Không có hai Application đang mở cho cùng `Job + Candidate`.
- Application terminal: `ACCEPTED`, `REJECTED`, `WITHDRAWN`.
- Candidate có thể reapply sau `REJECTED`, `WITHDRAWN` hoặc `WITHDRAWN + Offer=DECLINED`.
- Mỗi attempt là một Application mới; không reset Application cũ.
- `ACCEPTED` chặn reapply cho cùng Job.
- Job deadline không chặn pipeline đã tồn tại, trừ khi Job bị `CLOSED` hoặc policy đóng pipeline được kích hoạt.
- Mọi transition Application phải qua state-machine trong `ApplicationStatus`.

## 5. Interview

- Chỉ OWNER/RECRUITER của Company mới schedule/update Interview.
- Chỉ Application `SCREENING` mới tạo được vòng tiếp theo.
- Mỗi vòng có `roundNumber`, interviewer, thời gian, duration 30–120 phút; khi schedule phải ở tương lai và có location hoặc meeting URL.
- Không cho conflict Interviewer trong các lịch `SCHEDULED/CONFIRMED`.
- Candidate được confirm/decline/reschedule trước giờ bắt đầu.
- Mỗi vòng chỉ có tối đa một reschedule request đang chờ.
- Employer accept reschedule đưa vòng về `SCHEDULED` và yêu cầu Candidate confirm lại.
- Sau `scheduledAt + duration + 30 phút`, nếu vẫn `SCHEDULED/CONFIRMED`, scheduler chuyển `NO_SHOW`.
- Reminder Interview được gửi tối đa một lần cho mỗi lần schedule, khi còn tối đa 24 giờ.
- `NO_SHOW`, `CANCELLED`, `DECLINED` không tự làm Application terminal; Recruiter có thể tạo vòng mới khi policy cho phép.
- Workflow cạnh tranh dùng lock order: `Candidate → Job → Application → Interviewer → Interview` cho các đường phản hồi Candidate/scheduler; schedule/update nghiệp vụ cũng phải giữ thứ tự khóa nhất quán.

## 6. Scorecard

- Scorecard phải gắn với đúng Interview của Application.
- Chỉ lưu khi Interview `COMPLETED` và Application chưa terminal.
- Recommendation bắt buộc: `HIRE` hoặc `NO_HIRE`.
- Điểm từng tiêu chí trong `0..10`.
- INTERVIEWER chỉ xem scorecard do chính mình tạo trong Interview được phân công.
- OWNER/RECRUITER xem toàn bộ scorecard của vòng.
- Scorecard dùng optimistic locking.
- Offer chỉ được tạo khi vòng gần nhất đã `COMPLETED`, có scorecard và `HIRE > NO_HIRE`.
- Nếu vòng có interviewer được phân công, interviewer đó phải có scorecard `HIRE`; Recruiter/Owner không thể tạo HIRE để vượt qua `NO_HIRE` của interviewer.

## 7. Offer

- Offer chỉ được tạo sau Interview hợp lệ và đủ điều kiện scorecard.
- `salary > 0`.
- `startDate >= hôm nay`.
- `expiresAt <= startDate 00:00`.
- Một Application chỉ có một Offer record active.
- Offer gửi thành công đưa Application sang `OFFER`.
- Candidate chỉ được xử lý Offer của chính mình.
- Offer expiry dùng điều kiện `expiresAt <= now` và được kiểm tra mỗi 10 phút.
- Reminder Offer được gửi một lần khi còn tối đa 24 giờ trước hạn.
- Accept/Decline/Expire Offer và Application phải được cập nhật đồng bộ.
- Lock order chuẩn cho Offer response/expiry: `Job → Offer`.

## 8. Multiple Pending Offers và Headcount

```text
availableSlots = quantity - acceptedCount
```

- Được phép có nhiều Offer `PENDING`.
- Offer `PENDING` không làm tăng `acceptedCount`.
- Nếu `acceptedCount >= quantity`: **BLOCK** tạo Offer mới.
- Nếu `acceptedCount + pendingOfferCount + 1 > quantity`: **WARNING**, không block; Recruiter phải xác nhận rõ ràng mới gửi Offer.
- Nếu không vượt quota pending: gửi bình thường.
- Khi `acceptedCount >= quantity`, Job chuyển `CLOSED`; các Application còn mở bị `REJECTED`; Offer `PENDING` còn lại bị `CANCELLED` và Candidate liên quan được thông báo.
- Concurrent acceptance dùng lock `Job → Offer`, bảo đảm `acceptedCount` không vượt `quantity`.

## 9. Notification và Audit

- Notification chỉ thuộc đúng recipient.
- Sự kiện quan trọng phải tạo notification: Application status, Interview, Offer, Job moderation, Account.
- Recruitment notification phải tìm OWNER/RECRUITER hiện hành, không phụ thuộc creator cũ đã rời Company.
- Action quan trọng lưu Audit Log: actor, action, entity, old/new value, reason, timestamp.
- Audit Log chỉ dành cho Admin.

## 10. File và bảo mật

- CV chỉ PDF hợp lệ, tối đa 5 MB.
- Avatar JPG/PNG theo giới hạn kích thước.
- Storage dùng UUID và whitelist root.
- Không cho path traversal/symlink thoát khỏi storage root.
- Password dùng BCrypt.
- CSRF bật cho POST form.
- Route `/candidate/**`, `/employer/**`, `/admin/**` được bảo vệ theo role.
- Optimistic locking dùng cho Job, Interview, Company, CandidateEvaluation và các form moderation tương ứng.

## 11. Analytics

- Funnel dựa trên Application status history.
- `Offer Declined` tách khỏi `Withdrawn before Offer`.
- `WITHDRAWN` trong funnel không tính Application có Offer `DECLINED`.
- Offer Declined rate = số Application có Offer `DECLINED` / số Application đã đạt `OFFER` theo phạm vi báo cáo.
- Dashboard dùng aggregate query; không tải toàn bộ bảng Application chỉ để tính counter.

## 12. Ngoài phạm vi hiện tại

Không phải lỗi core của phiên bản này: chat nội bộ, AI matching, nhiều CV song song, Saved Search/Job Alert, HR onboarding, KYC doanh nghiệp, offer versioning và chính sách retention/anonymization hoàn chỉnh.
