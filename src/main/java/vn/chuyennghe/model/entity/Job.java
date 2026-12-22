package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

import vn.chuyennghe.common.util.DateUtils;

/**
 * Tin tuyển dụng.
 * <p>Lương lưu dưới dạng số (triệu VNĐ) để lọc/sắp xếp được; phần hiển thị
 * do các phương thức tiện ích bên dưới tính ra.
 */
@Entity
@Table(name = "jobs", indexes = {
        @Index(name = "idx_job_status_posted", columnList = "status,posted_at"),
        @Index(name = "idx_job_company_status", columnList = "company_id,status"),
        @Index(name = "idx_job_location_industry", columnList = "location,industry"),
        @Index(name = "idx_job_deadline_status", columnList = "deadline,status")
})
@Getter
@Setter
@NoArgsConstructor
@DynamicUpdate
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /** Nhà tuyển dụng đã tạo/đăng tin. */
    @ManyToOne
    @JoinColumn(name = "created_by")
    private User createdBy;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 120)
    private String industry;

    @Column(length = 120)
    private String location;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "employment_type", nullable = false, length = 30)
    private EmploymentType employmentType = EmploymentType.FULL_TIME;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private JobLevel level = JobLevel.STAFF;

    /** Lương tối thiểu / tối đa (đơn vị: triệu VNĐ). Null cả hai = thương lượng. */
    private Integer salaryMin;

    private Integer salaryMax;

    @Column(nullable = false)
    private boolean negotiable = false;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private JobStatus status = JobStatus.PENDING_APPROVAL;

    @Column(nullable = false)
    private boolean featured = false;

    /** Từ khoá phân tách bằng dấu phẩy, vd: "ReactJS, TypeScript". */
    @Column(length = 300)
    private String tags;

    /** Nội dung nhiều dòng, mỗi dòng một gạch đầu dòng. */
    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String description;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String requirements;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String benefits;

    private LocalDate deadline;

    @Column(name = "posted_at", nullable = false, updatable = false)
    private LocalDateTime postedAt = LocalDateTime.now();

    @Column(nullable = false)
    private int views = 0;

    /** Số lượng người cần tuyển cho tin. */
    @Column(nullable = false)
    private int quantity = 1;

    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    @Column(name = "rejection_reason")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String rejectionReason;

    /* ================= Tiện ích hiển thị cho template ================= */

    private static List<String> splitLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return Arrays.stream(text.split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.startsWith("- ") ? s.substring(2) : s)
                .toList();
    }

    public List<String> getDescriptionLines() {
        return splitLines(description);
    }

    public List<String> getRequirementLines() {
        return splitLines(requirements);
    }

    public List<String> getBenefitLines() {
        return splitLines(benefits);
    }

    public List<String> getTagList() {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** "18 – 28 triệu" | "Thương lượng". */
    public String getSalaryText() {
        if (negotiable || (salaryMin == null && salaryMax == null)) {
            return "Thương lượng";
        }
        if (salaryMin != null && salaryMax != null) {
            return salaryMin + " – " + salaryMax + " triệu";
        }
        if (salaryMin != null) {
            return "Từ " + salaryMin + " triệu";
        }
        return "Đến " + salaryMax + " triệu";
    }

    /** "Mới đăng" | "3 ngày trước". */
    public String getPostedLabel() {
        return DateUtils.timeAgo(postedAt);
    }

    public String getDeadlineText() {
        return deadline == null ? "—" : deadline.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    public boolean isDeadlinePassedAt(LocalDate today) {
        return deadline != null && today != null && deadline.isBefore(today);
    }
}
