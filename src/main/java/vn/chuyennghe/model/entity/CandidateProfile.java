package vn.chuyennghe.model.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * Hồ sơ / CV của ứng viên — dùng khi ứng tuyển (đính kèm) và khi nhà tuyển dụng xem CV.
 */
@Entity
@Table(name = "candidate_profiles")
@Getter
@Setter
@NoArgsConstructor
public class CandidateProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(length = 150)
    private String title;

    @Column(length = 30)
    private String phone;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String summary;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String experience;

    @Column(name = "experience_years")
    private Integer experienceYears;

    @Column
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    private String education;

    /** Kỹ năng phân tách bằng dấu phẩy. */
    @Column(length = 500)
    private String skills;

    @Column(name = "cv_original_name", length = 255)
    private String cvOriginalName;

    @Column(name = "cv_stored_path", length = 500)
    private String cvStoredPath;

    @Column(name = "cv_uploaded_at")
    private LocalDateTime cvUploadedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();

    /** Optimistic locking cho chỉnh sửa hồ sơ đồng thời. */
    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    /** Đã hoàn tất bước giới thiệu ban đầu sau lần đăng nhập đầu tiên hay chưa. */
    @Column(name = "onboarding_completed", nullable = false)
    private boolean onboardingCompleted = false;

    public CandidateProfile(User user) {
        this.user = user;
    }

    public List<String> getSkillList() {
        if (skills == null || skills.isBlank()) {
            return List.of();
        }
        return Arrays.stream(skills.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** Mức hoàn thiện hồ sơ 0–100 (đếm 6 mục: chức danh, điện thoại, giới thiệu, kinh nghiệm, học vấn, kỹ năng). */
    public int getCompletionPercent() {
        String[] fields = {title, phone, summary, experience, education, skills};
        int filled = 0;
        for (String f : fields) {
            if (f != null && !f.isBlank()) {
                filled++;
            }
        }
        return Math.round(filled * 100f / fields.length);
    }
}
