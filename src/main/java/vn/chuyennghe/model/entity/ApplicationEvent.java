package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

import vn.chuyennghe.common.util.DateUtils;

/**
 * Một mốc trong dòng thời gian xử lý đơn ứng tuyển.
 * <p>Ví dụ: "Đã nộp đơn ứng tuyển" (DONE) → "Nhà tuyển dụng đã xem hồ sơ" (DONE)
 * → "Mời phỏng vấn" (CURRENT) → "Kết quả" (chưa tới).
 */
@Entity
@Table(name = "application_events", uniqueConstraints = @UniqueConstraint(
        name = "uk_application_events_app_milestone", columnNames = {"application_id", "milestone_code"}))
@Getter
@Setter
@NoArgsConstructor
public class ApplicationEvent {

    /** Trạng thái hiển thị của mốc trên dòng thời gian. */
    public enum EventState {
        DONE("done"),
        CURRENT("current"),
        NONE("");

        private final String cssClass;

        EventState(String cssClass) {
            this.cssClass = cssClass;
        }

        public String getCssClass() {
            return cssClass;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(length = 300)
    private String note;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private EventState state = EventState.NONE;

    @Column(name = "event_time")
    private LocalDateTime eventTime;

    /**
     * Mã mốc cố định trên dòng thời gian — tra cứu không phụ thuộc thứ tự/index.
     * Null với các mốc phát sinh tự do từ dữ liệu cũ.
     */
    @Column(name = "milestone_code", length = 30)
    private String milestoneCode;

    /* ---- Mã 4 mốc chuẩn của đơn ứng tuyển ---- */
    public static final String CODE_SUBMITTED = "SUBMITTED";
    public static final String CODE_SCREENING = "SCREENING";
    public static final String CODE_INTERVIEW = "INTERVIEW";
    public static final String CODE_RESULT = "RESULT";

    public ApplicationEvent(String milestoneCode, String label, EventState state, LocalDateTime eventTime) {
        this.milestoneCode = milestoneCode;
        this.label = label;
        this.state = state;
        this.eventTime = eventTime;
    }

    /** Constructor tương thích ngược — mốc không gắn mã (dữ liệu cũ). */
    public ApplicationEvent(String label, EventState state, LocalDateTime eventTime) {
        this(null, label, state, eventTime);
    }

    /** Thời gian hiển thị dạng "dd/MM · HH:mm" (rỗng nếu chưa có). */
    public String getTimeText() {
        return DateUtils.formatDateTimeShort(eventTime);
    }
}
