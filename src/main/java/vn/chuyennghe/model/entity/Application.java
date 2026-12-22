package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import vn.chuyennghe.common.util.DateUtils;

/**
 * Đơn ứng tuyển: một ứng viên nộp cho một tin tuyển dụng.
 * <p>Giữ ảnh chụp (snapshot) hồ sơ tại thời điểm nộp để nhà tuyển dụng xem lại
 * đúng thông tin dù ứng viên có cập nhật hồ sơ sau này.
 */
@Entity
@Table(name = "applications",
        indexes = {
                @Index(name = "idx_applications_job_status_applied", columnList = "job_id,status,applied_at"),
                @Index(name = "idx_applications_candidate_applied", columnList = "candidate_id,applied_at"),
                @Index(name = "idx_applications_shortlisted", columnList = "shortlisted"),
                @Index(name = "idx_applications_favorite", columnList = "favorite")
        })
@Getter
@Setter
@NoArgsConstructor
public class Application {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private User candidate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private ApplicationStatus status = ApplicationStatus.SUBMITTED;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "submission_type", nullable = false, length = 30)
    private ApplicationSubmissionType submissionType = ApplicationSubmissionType.WEB_PROFILE;

    @Column(name = "cover_note")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String coverNote;

    /* ------ Snapshot hồ sơ lúc nộp ------ */

    @Column(name = "snapshot_name", length = 120)
    private String snapshotName;

    @Column(name = "snapshot_title", length = 150)
    private String snapshotTitle;

    @Column(name = "snapshot_email", length = 150)
    private String snapshotEmail;

    @Column(name = "snapshot_phone", length = 30)
    private String snapshotPhone;

    @Column(name = "snapshot_skills", length = 500)
    private String snapshotSkills;

    @Column(name = "snapshot_experience")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String snapshotExperience;

    @Column(name = "snapshot_experience_years")
    private Integer snapshotExperienceYears;

    @Column(name = "snapshot_summary")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String snapshotSummary;

    @Column(name = "snapshot_education")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String snapshotEducation;

    @Column(name = "snapshot_cv_original_name", length = 255)
    private String snapshotCvOriginalName;

    @Column(name = "snapshot_cv_stored_path", length = 500)
    private String snapshotCvStoredPath;

    @Column(name = "snapshot_job_title", length = 200)
    private String snapshotJobTitle;
    @Column(name = "snapshot_company_name", length = 150)
    private String snapshotCompanyName;
    @Column(name = "snapshot_job_location", length = 120)
    private String snapshotJobLocation;
    @Column(name = "snapshot_employment_type", length = 30)
    private String snapshotEmploymentType;
    @Column(name = "snapshot_salary_text", length = 100)
    private String snapshotSalaryText;

    @Column(name = "applied_at", nullable = false)
    private LocalDateTime appliedAt = LocalDateTime.now();

    /** Lý do cụ thể khi nhà tuyển dụng từ chối hồ sơ. */
    @Column(name = "rejection_reason")
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String rejectionReason;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    /** Dòng thời gian xử lý (nộp, xem hồ sơ, phỏng vấn, kết quả...). */
    @BatchSize(size = 50)
    @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ApplicationEvent> events = new ArrayList<>();

    @BatchSize(size = 50)
    @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("roundNumber ASC, scheduledAt ASC, id ASC")
    private List<Interview> interviews = new ArrayList<>();

    /** Lịch phỏng vấn mới nhất được nạp riêng cho trang Employer khi phân trang. */
    @Transient
    private Interview interview;

    /** Lịch sử transition thật của Application; không fetch cùng events/interviews. */
    @OneToMany(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("eventTime ASC, id ASC")
    private List<ApplicationStatusHistory> statusHistory = new ArrayList<>();

    /** Điểm trung bình scorecard của các thành viên tuyển dụng, nạp cho bảng ứng viên. */
    @Transient
    private double evaluationAverageScore;

    @Transient
    private int evaluationCount;

    @Transient
    private boolean talentPoolMember;

    @Transient private boolean jobPubliclyAvailable;
    @Transient private String jobAvailabilityLabel;

    @Column(name = "shortlisted", nullable = false)
    private boolean shortlisted = false;

    @Column(name = "favorite", nullable = false)
    private boolean favorite = false;

    @OneToOne(mappedBy = "application", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private Offer offer;

    public void addEvent(ApplicationEvent event) {
        event.setApplication(this);
        events.add(event);
    }

    public void addInterview(Interview interview) {
        interview.setApplication(this);
        interviews.add(interview);
    }

    public Interview getLatestInterviewFromLoadedHistory() {
        return interviews == null || interviews.isEmpty() ? null
                : interviews.stream().max(java.util.Comparator.comparing(Interview::getRoundNumber)
                .thenComparing(Interview::getScheduledAt, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))
                .thenComparing(Interview::getId, java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))).orElse(null);
    }

    /* ---------- Tiện ích ---------- */

    public String getStatusLabel() {
        if (status == null) return "";
        // Ứng viên từ chối offer được lưu là WITHDRAWN (không thêm enum để khỏi đổi schema); hiển thị riêng
        // để nhà tuyển dụng không nhầm với việc ứng viên rút đơn giữa chừng.
        if (isOfferDeclined()) return "Đã từ chối offer";
        return status.getLabel();
    }

    /** Đơn kết thúc vì ứng viên từ chối offer (khác với tự rút đơn khi chưa có offer). */
    public boolean isOfferDeclined() {
        return status == ApplicationStatus.WITHDRAWN && offer != null && offer.getStatus() == OfferStatus.DECLINED;
    }

    public String getStatusCss() {
        return status == null ? "" : status.getCssClass();
    }

    /** Ngày nộp dạng dd/MM/yyyy cho giao diện. */
    public String getAppliedText() {
        return DateUtils.formatDate(appliedAt);
    }

    public String getHistoricalJobTitle() { return snapshotJobTitle != null ? snapshotJobTitle : job == null ? "Vị trí tuyển dụng" : job.getTitle(); }
    public String getHistoricalCompanyName() { return snapshotCompanyName != null ? snapshotCompanyName : job == null || job.getCompany() == null ? "Công ty" : job.getCompany().getName(); }
    public String getHistoricalJobLocation() { return snapshotJobLocation != null ? snapshotJobLocation : job == null ? null : job.getLocation(); }
    public String getHistoricalEmploymentType() {
        if (snapshotEmploymentType != null) try { return EmploymentType.valueOf(snapshotEmploymentType).getLabel(); } catch (IllegalArgumentException ignored) { return snapshotEmploymentType; }
        return job == null || job.getEmploymentType() == null ? null : job.getEmploymentType().getLabel();
    }
    public String getHistoricalSalaryText() { return snapshotSalaryText != null ? snapshotSalaryText : job == null ? null : job.getSalaryText(); }
}
