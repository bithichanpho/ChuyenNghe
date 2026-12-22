package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;
import vn.chuyennghe.common.util.DateUtils;

import java.time.LocalDateTime;

@Entity
@Table(name = "interviews",
        uniqueConstraints = @UniqueConstraint(name = "uk_interviews_application_round", columnNames = {"application_id", "round_number"}),
        indexes = {
                @Index(name = "idx_interviews_application_round", columnList = "application_id,round_number"),
                @Index(name = "idx_interviews_scheduled", columnList = "scheduled_at"),
                @Index(name = "idx_interviews_interviewer_user", columnList = "interviewer_user_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class Interview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(name = "round_number", nullable = false)
    private int roundNumber = 1;

    @Column(name = "round_title", length = 120)
    private String roundTitle;

    @Column(name = "scheduled_at", nullable = false)
    private LocalDateTime scheduledAt;

    /** Thời lượng dùng để phát hiện khoảng thời gian bị trùng lịch. Mặc định 60 phút. */
    @Column(name = "duration_minutes", nullable = false)
    @ColumnDefault("60")
    private int durationMinutes = 60;

    @Column(length = 250)
    private String location;

    @Column(name = "meeting_url", length = 500)
    private String meetingUrl;

    /** User thực tế được phân công phỏng vấn; có thể null với lịch chưa được gán người. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interviewer_user_id")
    private User interviewerUser;

    /** Snapshot tên người phỏng vấn cho dữ liệu cũ / lịch sử hiển thị. */
    @Column(length = 150)
    private String interviewer;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String note;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private InterviewStatus status = InterviewStatus.SCHEDULED;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String result;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "candidate_responded_at")
    private LocalDateTime candidateRespondedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "candidate_response_type", length = 20)
    private CandidateInterviewResponse candidateResponseType;

    @Column(name = "candidate_response_note")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String candidateResponseNote;

    @Column(name = "reschedule_requested_at")
    private LocalDateTime rescheduleRequestedAt;

    @Column(name = "requested_scheduled_at")
    private LocalDateTime requestedScheduledAt;

    @Column(name = "reschedule_reason")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String rescheduleReason;

    /** Thời điểm đã gửi nhắc lịch gần nhất để scheduler không gửi trùng. */
    @Column(name = "reminder_sent_at")
    private LocalDateTime reminderSentAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    public String getScheduledText() {
        return DateUtils.formatDateTimeShort(scheduledAt);
    }

    public String getDisplayTitle() {
        if (roundTitle != null && !roundTitle.isBlank()) return roundTitle;
        return "Vòng " + roundNumber;
    }

    public String getInterviewerDisplayName() {
        if (interviewerUser != null && interviewerUser.getFullName() != null && !interviewerUser.getFullName().isBlank()) {
            return interviewerUser.getFullName();
        }
        return interviewer == null || interviewer.isBlank() ? "Chưa gán người phỏng vấn" : interviewer;
    }
}
