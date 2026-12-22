package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notifications_recipient_created", columnList = "recipient_id,created_at"),
        @Index(name = "idx_notifications_interview", columnList = "interview_id")
})
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    /** Lịch phỏng vấn liên quan, dùng để email có thể hiển thị đầy đủ chi tiết lịch. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interview_id")
    private Interview interview;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private NotificationType type = NotificationType.SYSTEM;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false)
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String message;

    @Column(length = 500)
    private String link;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    /** Thời điểm Gmail thông báo được gửi thành công; null nếu chưa gửi hoặc gửi lỗi. */
    @Column(name = "email_sent_at")
    private LocalDateTime emailSentAt;

    /** Lỗi gửi Gmail gần nhất, dùng để chẩn đoán mà không làm hỏng workflow nghiệp vụ. */
    @Column(name = "email_error")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String emailError;

    public boolean isRead() {
        return readAt != null;
    }
}
