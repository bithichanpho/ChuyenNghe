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
 * Người dùng hệ thống — 3 vai trò: ứng viên, nhà tuyển dụng, quản trị viên.
 * <p>Tài khoản nhà tuyển dụng gắn với một {@link Company}.
 */
@Entity
@Table(name = "users",
        uniqueConstraints = @UniqueConstraint(name = "uk_users_email", columnNames = "email"),
        indexes = @Index(name = "idx_users_company_membership_role", columnList = "company_id,company_membership_status,company_member_role"))
@Getter
@Setter
@NoArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String email;

    /** Mật khẩu đã băm bằng BCrypt — không bao giờ lưu mật khẩu thô. */
    @Column(nullable = false, length = 100)
    private String password;

    @Column(nullable = false, length = 120)
    private String fullName;

    /** Đường dẫn tuyệt đối tới avatar đã lưu trên máy chủ; null = dùng initials. */
    @Column(name = "avatar_stored_path", length = 500)
    private String avatarStoredPath;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Role role = Role.CANDIDATE;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private UserStatus status = UserStatus.ACTIVE;

    /** Trạng thái trước khi bị khoá — để mở khoá trả về đúng trạng thái cũ. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status_before_lock", length = 30)
    private UserStatus statusBeforeLock;

    /** Email đã được xác minh qua liên kết gửi tới Gmail/SMTP cấu hình của hệ thống. */
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "email_verified_at")
    private LocalDateTime emailVerifiedAt;

    /** Thời điểm và phiên bản văn bản pháp lý được chấp thuận khi đăng ký. */
    @Column(name = "terms_accepted_at")
    private LocalDateTime termsAcceptedAt;

    @Column(name = "terms_version", length = 30)
    private String termsVersion;

    @Column(name = "privacy_version", length = 30)
    private String privacyVersion;

    /** Công ty của nhà tuyển dụng (null với ứng viên / quản trị viên). */
    @ManyToOne
    @JoinColumn(name = "company_id")
    private Company company;

    /** Trạng thái thành viên trong công ty. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "company_membership_status", nullable = false, length = 30)
    private CompanyMembershipStatus companyMembershipStatus = CompanyMembershipStatus.NONE;

    /**
     * Vai trò nghiệp vụ của thành viên. Cho phép null để tương thích dữ liệu hiện hữu chưa có vai trò nghiệp vụ tách riêng; getter hiệu lực suy ra vai trò từ membership khi cần.
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "company_member_role", length = 30)
    private CompanyMemberRole companyMemberRole;

    /** Optimistic locking để tránh ghi đè thay đổi đồng thời. */
    @Version
    @Column(name = "version_no", nullable = false)
    private long version;

    /** Tăng khi credential đổi để mọi phiên đăng nhập cũ bị thu hồi ở request kế tiếp. */
    @Column(name = "security_version", nullable = false)
    private long securityVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public User(String email, String password, String fullName, Role role) {
        this.email = email;
        this.password = password;
        this.fullName = fullName;
        this.role = role;
    }

    /* ---------- Tiện ích hiển thị cho template ---------- */

    /** Ký tự viết tắt hiển thị trong avatar (vd: "Trần Minh Anh" → "TA"). */
    public String getInitials() {
        if (fullName == null || fullName.isBlank()) {
            return "?";
        }
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isEmployer() {
        return role == Role.EMPLOYER;
    }

    public boolean isCandidate() {
        return role == Role.CANDIDATE;
    }

    public boolean hasAvatar() {
        return avatarStoredPath != null && !avatarStoredPath.isBlank();
    }

    /** Vai trò hiệu lực, tương thích với tài khoản cũ chưa có company_member_role. */
    public CompanyMemberRole getEffectiveCompanyMemberRole() {
        if (companyMemberRole != null) return companyMemberRole;
        if (companyMembershipStatus == CompanyMembershipStatus.OWNER) return CompanyMemberRole.OWNER;
        if (companyMembershipStatus == CompanyMembershipStatus.ACTIVE) return CompanyMemberRole.RECRUITER;
        return null;
    }

    public String getCompanyMemberRoleLabel() {
        CompanyMemberRole effective = getEffectiveCompanyMemberRole();
        return effective == null ? "Chưa phân quyền" : effective.getLabel();
    }

    public boolean isCompanyOwner() {
        return getEffectiveCompanyMemberRole() == CompanyMemberRole.OWNER;
    }

    public boolean isRecruiter() {
        CompanyMemberRole role = getEffectiveCompanyMemberRole();
        return role == CompanyMemberRole.OWNER || role == CompanyMemberRole.RECRUITER;
    }

    public boolean isInterviewer() {
        return getEffectiveCompanyMemberRole() == CompanyMemberRole.INTERVIEWER;
    }

    public String getAvatarUrl() {
        return hasAvatar() ? "/profile/avatar" : null;
    }

    public String getRoleLabel() {
        return role == null ? "" : role.getLabel();
    }

    /** Ngày tham gia dạng dd/MM/yyyy cho giao diện quản trị. */
    public String getJoinedText() {
        return DateUtils.formatDate(createdAt);
    }
}
