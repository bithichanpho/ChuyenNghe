package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.INotificationRepository;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    private final INotificationRepository repository;
    private final NotificationEmailService notificationEmailService;
    private final Clock clock;

    @Transactional
    public Notification notify(User recipient, NotificationType type, String title, String message, String link) {
        if (recipient == null) return null;
        Notification n = new Notification();
        n.setRecipient(recipient);
        n.setType(type == null ? NotificationType.SYSTEM : type);
        n.setTitle(limit(title, 200));
        n.setMessage(limit(message, 1000));
        n.setLink(limit(link, 500));
        n.setCreatedAt(LocalDateTime.now(clock));
        Notification saved = repository.save(n);
        if (isCandidateApplicationNotification(saved)) {
            notificationEmailService.sendAfterCommit(saved.getId());
        }
        return saved;
    }

    /** Cắt chuỗi để không vượt độ dài cột (tránh DataIntegrityViolation khi lý do dài). */
    static String limit(String value, int max) {
        if (value == null || value.length() <= max) return value;
        return value.substring(0, max - 1) + "…";
    }

    public List<Notification> latest(User user) {
        return repository.findTop20ByRecipientOrderByCreatedAtDesc(user);
    }

    public long unreadCount(User user) {
        return user == null ? 0 : repository.countByRecipientAndReadAtIsNull(user);
    }

    @Transactional
    public void markRead(Long id, User user) {
        Notification n = repository.findById(id)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy thông báo #" + id));
        if (n.getRecipient() == null || user == null || !n.getRecipient().getId().equals(user.getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác thông báo này.");
        }
        n.setReadAt(LocalDateTime.now(clock));
    }

    @Transactional
    public void markAllRead(User user) {
        if (user == null) return;
        repository.markAllRead(user.getId(), LocalDateTime.now(clock));
    }


    private boolean isCandidateApplicationNotification(Notification notification) {
        if (notification == null || notification.getRecipient() == null || !notification.getRecipient().isCandidate()) {
            return false;
        }
        NotificationType type = notification.getType();
        return type == NotificationType.APPLICATION_STATUS
                || type == NotificationType.INTERVIEW
                || type == NotificationType.OFFER;
    }

    public void applicationStatus(Application app, ApplicationStatus newStatus) {
        applicationStatus(app, newStatus, null);
    }

    public void applicationStatus(Application app, ApplicationStatus newStatus, String detail) {
        // SCREENING is an internal recruiter-processing step; it is intentionally silent for candidates.
        if (app == null || app.getCandidate() == null || newStatus == null
                || newStatus == ApplicationStatus.SCREENING) return;
        String title = "Cập nhật đơn ứng tuyển";
        String message = "Đơn ứng tuyển cho vị trí “" + app.getJob().getTitle() + "” đã chuyển sang “"
                + newStatus.getLabel() + "”.";
        if (detail != null && !detail.isBlank()) {
            message += " " + detail.trim();
        }
        notify(app.getCandidate(), NotificationType.APPLICATION_STATUS, title, message, "/candidate/applications");
    }

    public void interview(Application app, String actionMessage) {
        if (app == null || app.getCandidate() == null) return;
        notify(app.getCandidate(), NotificationType.INTERVIEW, "Lịch phỏng vấn",
                actionMessage + " — " + app.getJob().getTitle(), "/candidate/applications");
    }

    /**
     * Thông báo lịch phỏng vấn có liên kết tới entity Interview để email có thể
     * render thành một form/card đầy đủ: thời gian, hình thức, địa điểm/link, người phỏng vấn, ghi chú.
     */
    @Transactional
    public Notification interview(Application app, Interview interview, String actionMessage) {
        if (app == null || app.getCandidate() == null || interview == null) return null;

        String jobTitle = app.getJob() == null ? "vị trí tuyển dụng" : app.getJob().getTitle();
        String message = buildInterviewMessage(interview, actionMessage, jobTitle);

        Notification n = new Notification();
        n.setRecipient(app.getCandidate());
        n.setType(NotificationType.INTERVIEW);
        n.setTitle("Lịch phỏng vấn");
        n.setMessage(message);
        n.setLink("/candidate/applications#interview-" + interview.getId());
        n.setInterview(interview);
        n.setCreatedAt(LocalDateTime.now(clock));
        Notification saved = repository.save(n);
        notificationEmailService.sendAfterCommit(saved.getId());
        return saved;
    }

    private String buildInterviewMessage(Interview interview, String actionMessage, String jobTitle) {
        StringBuilder sb = new StringBuilder();
        if (actionMessage != null && !actionMessage.isBlank()) {
            sb.append(actionMessage.trim()).append(" ");
        }
        sb.append("Vị trí: ").append(jobTitle).append(". ");
        sb.append("Thời gian: ").append(interview.getScheduledText()).append(". ");
        if (interview.getLocation() != null && !interview.getLocation().isBlank()) {
            sb.append("Địa điểm: ").append(interview.getLocation().trim()).append(". ");
        }
        if (interview.getMeetingUrl() != null && !interview.getMeetingUrl().isBlank()) {
            sb.append("Link họp: ").append(interview.getMeetingUrl().trim()).append(". ");
        }
        if (interview.getInterviewerDisplayName() != null && !interview.getInterviewerDisplayName().isBlank()) {
            sb.append("Người phỏng vấn: ").append(interview.getInterviewerDisplayName().trim()).append(". ");
        }
        if (interview.getNote() != null && !interview.getNote().isBlank()) {
            sb.append("Ghi chú: ").append(interview.getNote().trim());
        }
        String message = sb.toString().trim();
        // notifications.message is NVARCHAR(1000); email dùng entity Interview để render ghi chú đầy đủ.
        return message.length() <= 1000 ? message : message.substring(0, 997) + "…";
    }

    public void offer(Application app, String actionMessage) {
        if (app == null || app.getCandidate() == null) return;
        notify(app.getCandidate(), NotificationType.OFFER, "Đề nghị làm việc",
                actionMessage + " — " + app.getJob().getTitle(), "/candidate/applications");
    }
}
