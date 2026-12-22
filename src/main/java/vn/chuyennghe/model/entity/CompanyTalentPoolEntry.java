package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "company_talent_pool",
        uniqueConstraints = @UniqueConstraint(name = "uk_company_talent_candidate", columnNames = {"company_id", "candidate_id"}),
        indexes = @Index(name = "idx_talent_pool_company", columnList = "company_id"))
@Getter @Setter @NoArgsConstructor
public class CompanyTalentPoolEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) @JoinColumn(name = "company_id", nullable = false)
    private Company company;
    @ManyToOne(optional = false, fetch = FetchType.LAZY) @JoinColumn(name = "candidate_id", nullable = false)
    private User candidate;
    @Column @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String note;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt = LocalDateTime.now();
    @Version @Column(name = "version_no", nullable = false) private long version;
}
