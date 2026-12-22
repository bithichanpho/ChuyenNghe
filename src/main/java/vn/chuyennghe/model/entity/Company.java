package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Công ty / doanh nghiệp tuyển dụng.
 */
@Entity
@Table(name = "companies", uniqueConstraints = @UniqueConstraint(
        name = "uk_companies_normalized_name", columnNames = "normalized_name"))
@Getter
@Setter
@NoArgsConstructor
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "normalized_name", nullable = false, length = 150)
    private String normalizedName;

    /** 2–3 ký tự hiển thị trên logo ô vuông (vd: "SC"). */
    @Column(length = 10)
    private String mark;

    @Column(length = 120)
    private String sector;

    @Column(name = "size_label", length = 50)
    private String sizeLabel;

    @Column(length = 120)
    private String location;

    @Column(name = "founded_year", length = 10)
    private String foundedYear;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String about;

    /** Các giá trị văn hoá, phân tách bằng dòng mới. */
    @Column(name = "values_text")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String valuesText;

    /** Tên file ảnh thư viện (đặt trong assets/img). */
    @Column(length = 120)
    private String gallery1;

    @Column(length = 120)
    private String gallery2;

    @Column(nullable = false)
    private boolean verified = false;

    /**
     * Chủ công ty. Có thể null vì một công ty mới có thể tồn tại trước khi được nhận/claim.
     *
     * <p>Dùng ManyToOne ở tầng JPA thay vì OneToOne để Hibernate không tự sinh
     * UNIQUE(owner_id). Hệ thống cần cho phép nhiều công ty chưa có owner. Business
     * rule "một owner chỉ có một công ty" được kiểm tra ở CompanyService; migrations
     * tạo unique index cho owner_id khác NULL trên các database production hỗ trợ.</p>
     */
    @ManyToOne
    @JoinColumn(name = "owner_id")
    private User owner;

    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Company(String name, String mark, String sector, String location) {
        this.name = name;
        this.mark = mark;
        this.sector = sector;
        this.location = location;
    }

    @PrePersist
    @PreUpdate
    void maintainNormalizedName() {
        if (name != null) {
            normalizedName = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC)
                    .replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        }
    }

    /* ---------- Tiện ích hiển thị ---------- */

    public List<String> getValueList() {
        if (valuesText == null || valuesText.isBlank()) {
            return List.of();
        }
        return Arrays.stream(valuesText.split("\n")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** Danh sách ảnh thư viện để hiển thị (bỏ ảnh trống). */
    public List<String> getGalleryImages() {
        List<String> images = new ArrayList<>();
        if (gallery1 != null && !gallery1.isBlank()) {
            images.add(gallery1);
        }
        if (gallery2 != null && !gallery2.isBlank()) {
            images.add(gallery2);
        }
        return images;
    }
}
