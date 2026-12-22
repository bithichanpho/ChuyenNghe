package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs", indexes = {
        @Index(name = "idx_audit_logs_created", columnList = "created_at"),
        @Index(name = "idx_audit_logs_entity", columnList = "entity_type,entity_id"),
        @Index(name = "idx_audit_logs_company_context", columnList = "company_context_id")
})
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @Column(name = "actor_email", length = 150)
    private String actorEmail;

    @Column(name = "actor_name", length = 120)
    private String actorName;

    @Column(nullable = false, length = 80)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 50)
    private String entityType;

    @Column(name = "entity_id")
    private Long entityId;

    /** Company tại thời điểm event; không phụ thuộc membership hiện tại của actor/target. */
    @Column(name = "company_context_id")
    private Long companyContextId;

    @Column(name = "old_value")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String oldValue;

    @Column(name = "new_value")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String newValue;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public String getActorDisplay() {
        if (actorName != null && !actorName.isBlank()) return actorName;
        if (actorEmail != null && !actorEmail.isBlank()) return actorEmail;
        return "Hệ thống";
    }
}
