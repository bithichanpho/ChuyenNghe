package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.chuyennghe.common.util.DateUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "offers", uniqueConstraints = @UniqueConstraint(
        name = "uk_offers_application", columnNames = "application_id"))
@Getter
@Setter
@NoArgsConstructor
public class Offer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "application_id", nullable = false, unique = true)
    private Application application;

    /** Lương đề nghị theo triệu VNĐ/tháng. */
    @Column(nullable = false)
    private Integer salary;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String benefits;

    @Column(name = "contract_type", length = 80)
    private String contractType;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String note;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private OfferStatus status = OfferStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    /** Thời điểm đã gửi nhắc hạn phản hồi; null = chưa nhắc. Scheduler dùng để không gửi trùng. */
    @Column(name = "reminder_sent_at")
    private LocalDateTime reminderSentAt;

    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    /** Offer hết hạn tại thời điểm now (bao gồm đúng mốc expiresAt). */
    public boolean isExpiredAt(LocalDateTime now) {
        return expiresAt != null && now != null && !expiresAt.isAfter(now) && status == OfferStatus.PENDING;
    }

    public String getStartDateText() {
        return DateUtils.formatDate(startDate);
    }

    public String getExpiresAtText() {
        return DateUtils.formatDateTimeShort(expiresAt);
    }

    public String getSalaryText() {
        return salary == null ? "—" : salary + " triệu/tháng";
    }
}
