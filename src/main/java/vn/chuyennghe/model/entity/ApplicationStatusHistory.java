package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Lịch sử chuyển trạng thái thực tế của một đơn ứng tuyển, dùng cho analytics và audit. */
@Entity
@Table(name = "application_status_history", indexes = {
        @Index(name = "idx_app_status_history_app_time", columnList = "application_id,event_time"),
        @Index(name = "idx_app_status_history_event_time", columnList = "event_time"),
        @Index(name = "idx_app_status_history_to_status", columnList = "to_status,event_time")
})
@Getter
@Setter
@NoArgsConstructor
public class ApplicationStatusHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "from_status", length = 30)
    private ApplicationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "to_status", nullable = false, length = 30)
    private ApplicationStatus toStatus;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @Column(name = "event_time", nullable = false)
    private LocalDateTime eventTime = LocalDateTime.now();

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String note;

    public ApplicationStatusHistory(Application application, ApplicationStatus fromStatus, ApplicationStatus toStatus,
                                    User actor, LocalDateTime eventTime, String note) {
        this.application = application;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actor = actor;
        this.eventTime = eventTime == null ? LocalDateTime.now() : eventTime;
        this.note = note;
    }
}
