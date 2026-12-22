package vn.chuyennghe.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.chuyennghe.model.entity.Notification;
import vn.chuyennghe.model.entity.NotificationType;
import vn.chuyennghe.repository.INotificationRepository;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.Clock;

/**
 * Gửi email cho notification sau khi transaction nghiệp vụ đã commit.
 * Email lỗi không làm rollback thao tác tuyển dụng; lỗi được ghi lại trên Notification.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationEmailService {

    private final INotificationRepository notificationRepository;
    private final JavaMailSender mailSender;
    private final org.springframework.transaction.PlatformTransactionManager transactionManager;
    private final Clock clock;

    @Value("${app.public-base-url:http://localhost:8080}")
    private String publicBaseUrl;

    @Value("${app.mail.notification.from:${spring.mail.username:}}")
    private String from;

    @Value("${app.notification-email.enabled:true}")
    private boolean enabled;

    public void sendAfterCommit(Long notificationId) {
        if (!enabled || notificationId == null) return;

        Runnable task = () -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> sendSafely(notificationId));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    protected void sendSafely(Long notificationId) {
        Notification notification = notificationRepository.findById(notificationId).orElse(null);
        if (notification == null || notification.getRecipient() == null) return;
        if (notification.getEmailSentAt() != null) return;
        if (!isEmailEligible(notification.getType())) return;

        var recipient = notification.getRecipient();
        if (recipient.getEmail() == null || recipient.getEmail().isBlank() || !recipient.isEmailVerified()) {
            return;
        }
        if (from == null || from.isBlank()) {
            markError(notification, "Hệ thống chưa cấu hình địa chỉ Gmail SMTP gửi thông báo.");
            return;
        }

        String link = notification.getLink() == null || notification.getLink().isBlank()
                ? publicBaseUrl.replaceAll("/$", "")
                : publicBaseUrl.replaceAll("/$", "") + notification.getLink();
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(recipient.getEmail());
            helper.setSubject(notification.getTitle());
            helper.setText(html(notification, link), true);
            mailSender.send(message);

            notification.setEmailSentAt(LocalDateTime.now(clock));
            notification.setEmailError(null);
            notificationRepository.save(notification);
        } catch (MessagingException | MailException ex) {
            log.error("Không thể gửi email notification #{} tới {}", notificationId, recipient.getEmail(), ex);
            markError(notification, "Không thể gửi Gmail: " + safeMessage(ex));
        }
    }

    private boolean isEmailEligible(NotificationType type) {
        return type == NotificationType.APPLICATION_STATUS
                || type == NotificationType.INTERVIEW
                || type == NotificationType.OFFER;
    }

    private void markError(Notification notification, String error) {
        notification.setEmailError(error);
        notificationRepository.save(notification);
    }

    private String html(Notification notification, String link) {
        String button = "";
        if (notification.getLink() != null && !notification.getLink().isBlank()) {
            button = "<p style=\"margin-top:20px\"><a href=\"" + escapeAttribute(link) + "\" style=\"display:inline-block;background:#111827;color:#fff;padding:11px 16px;border-radius:8px;text-decoration:none\">Mở trên Chuyện Nghề</a></p>";
        }

        if (notification.getType() == NotificationType.INTERVIEW && notification.getInterview() != null) {
            return interviewHtml(notification, link, button);
        }

        return """
                <!doctype html>
                <html lang="vi">
                <body style="font-family:Arial,sans-serif;line-height:1.65;color:#202124;background:#f7f7f5;padding:24px">
                  <div style="max-width:680px;margin:auto;background:#fff;border:1px solid #e8e8e4;border-radius:14px;padding:28px">
                    <div style="font-size:12px;color:#6b7280;margin-bottom:8px">CHUYỆN NGHỀ · THÔNG BÁO</div>
                    <h2 style="margin:0 0 12px;color:#111827">%s</h2>
                    <p>Xin chào %s,</p>
                    <p>%s</p>
                    %s
                    <p style="font-size:12px;color:#6b7280">Bạn nhận được email này vì có thay đổi liên quan đến đơn ứng tuyển của bạn trên Chuyện Nghề.</p>
                  </div>
                </body>
                </html>
                """.formatted(escape(notification.getTitle()), escape(notification.getRecipient().getFullName()),
                escape(notification.getMessage()), button);
    }

    private String interviewHtml(Notification notification, String link, String button) {
        var interview = notification.getInterview();
        var app = interview.getApplication();
        var job = app == null ? null : app.getJob();
        var company = job == null ? null : job.getCompany();
        String meeting = meetingType(interview.getMeetingUrl());
        String locationRow = interview.getLocation() != null && !interview.getLocation().isBlank()
                ? row("Hình thức", "Tại văn phòng") + row("Địa điểm", escape(interview.getLocation()))
                : row("Hình thức", meeting) + row("Link họp", linkAnchor(interview.getMeetingUrl()));

        String note = interview.getNote() == null || interview.getNote().isBlank()
                ? ""
                : "<div style=\"margin-top:18px;padding:14px 16px;background:#fafaf8;border:1px solid #ecece7;border-radius:10px\"><div style=\"font-size:12px;color:#6b7280;margin-bottom:5px\">GHI CHÚ</div><div>"
                + escape(interview.getNote()) + "</div></div>";

        return """
                <!doctype html>
                <html lang="vi">
                <body style="font-family:Arial,sans-serif;line-height:1.65;color:#202124;background:#f7f7f5;padding:24px">
                  <div style="max-width:680px;margin:auto;background:#fff;border:1px solid #e8e8e4;border-radius:14px;padding:28px">
                    <div style="font-size:12px;color:#6b7280;margin-bottom:8px">CHUYỆN NGHỀ · LỊCH PHỎNG VẤN</div>
                    <h2 style="margin:0 0 10px;color:#111827">Lịch phỏng vấn của bạn đã được cập nhật</h2>
                    <p>Xin chào %s,</p>
                    <p>%s</p>
                    <div style="margin-top:18px;border:1px solid #e8e8e4;border-radius:12px;overflow:hidden">
                      %s
                      %s
                      %s
                      %s
                      %s
                    </div>
                    %s
                    %s
                    <p style="font-size:12px;color:#6b7280;margin-top:22px">Bạn nhận được email này vì có thay đổi liên quan đến lịch phỏng vấn trong đơn ứng tuyển trên Chuyện Nghề.</p>
                  </div>
                </body>
                </html>
                """.formatted(
                    escape(notification.getRecipient().getFullName()),
                    escape(notification.getMessage()),
                    row("Vị trí", escape(job == null ? "—" : job.getTitle())),
                    row("Công ty", escape(company == null ? "—" : company.getName())),
                    row("Thời gian", escape(interview.getScheduledText())),
                    locationRow,
                    row("Người phỏng vấn", escape(nullToDash(interview.getInterviewerDisplayName()))),
                    note, button);
    }

    private String row(String label, String value) {
        return "<div style=\"display:flex;gap:18px;padding:12px 14px;border-bottom:1px solid #eeeeea\"><div style=\"width:120px;flex:none;color:#6b7280;font-size:12px\">"
                + escape(label) + "</div><div style=\"font-size:14px;word-break:break-word\">" + value + "</div></div>";
    }

    private String linkAnchor(String url) {
        if (url == null || url.isBlank()) return "—";
        return "<a href=\"" + escapeAttribute(url) + "\" style=\"color:#111827\">" + escape(url) + "</a>";
    }

    private String meetingType(String url) {
        if (url == null) return "Online";
        String host = "";
        try { host = java.net.URI.create(url).getHost(); } catch (IllegalArgumentException ignored) { }
        if (host != null && host.toLowerCase(java.util.Locale.ROOT).endsWith("meet.google.com")) return "Google Meet";
        if (host != null && (host.equalsIgnoreCase("zoom.us") || host.toLowerCase(java.util.Locale.ROOT).endsWith(".zoom.us"))) return "Zoom";
        return "Online";
    }

    private String nullToDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    private String escapeAttribute(String value) {
        return escape(value).replace("'", "&#39;");
    }

    private String safeMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) return ex.getClass().getSimpleName();
        return message.length() > 900 ? message.substring(0, 900) : message;
    }
}
