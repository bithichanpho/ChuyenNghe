package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import vn.chuyennghe.model.entity.EmploymentType;
import vn.chuyennghe.model.entity.JobLevel;
import vn.chuyennghe.repository.IUserRepository;

import java.util.List;

/**
 * Bổ sung dữ liệu dùng chung cho mọi trang:
 * <ul>
 *   <li>Danh mục ngành nghề / địa điểm / loại hình / cấp bậc (cho ô tìm kiếm và bộ lọc)</li>
 *   <li>{@code currentUser} — tài khoản đang đăng nhập (null nếu khách)</li>
 * </ul>
 */
@ControllerAdvice
@RequiredArgsConstructor
public class GlobalModelAdvice {

    public static final List<String> INDUSTRIES = List.of(
            "Công nghệ thông tin",
            "Thiết kế & Sáng tạo",
            "Kinh doanh & Bán hàng",
            "Marketing & Truyền thông",
            "Tài chính & Kế toán",
            "Giáo dục & Đào tạo",
            "Y tế & Sức khỏe",
            "Du lịch & Nhà hàng",
            "Logistics & Vận tải",
            "Nhân sự & Hành chính",
            "Sản xuất & Kiểm soát chất lượng");

    public static final List<String> LOCATIONS = List.of(
            "TP. Hồ Chí Minh", "Hà Nội", "Đà Nẵng", "Bình Dương", "Cần Thơ", "Remote");

    private final IUserRepository userRepository;
    private final vn.chuyennghe.service.NotificationService notificationService;

    @ModelAttribute
    public void addGlobalAttributes(Model model, Authentication authentication) {
        model.addAttribute("industries", INDUSTRIES);
        model.addAttribute("locations", LOCATIONS);
        model.addAttribute("employmentTypes", EmploymentType.values());
        model.addAttribute("jobLevels", JobLevel.values());

        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            userRepository.findByEmail(authentication.getName())
                    .ifPresent(user -> {
                        model.addAttribute("currentUser", user);
                        model.addAttribute("unreadNotificationCount", notificationService.unreadCount(user));
                        boolean baseMember = user.isEmployer() && user.isEmailVerified()
                                && user.getStatus() == vn.chuyennghe.model.entity.UserStatus.ACTIVE
                                && user.getCompany() != null && user.getCompany().isVerified()
                                && (user.getCompanyMembershipStatus() == vn.chuyennghe.model.entity.CompanyMembershipStatus.OWNER
                                    || user.getCompanyMembershipStatus() == vn.chuyennghe.model.entity.CompanyMembershipStatus.ACTIVE);
                        var role = user.getEffectiveCompanyMemberRole();
                        boolean owner = baseMember && role == vn.chuyennghe.model.entity.CompanyMemberRole.OWNER
                                && user.getCompany().getOwner() != null
                                && user.getId().equals(user.getCompany().getOwner().getId());
                        boolean recruiter = baseMember && role == vn.chuyennghe.model.entity.CompanyMemberRole.RECRUITER;
                        boolean interviewer = baseMember && role == vn.chuyennghe.model.entity.CompanyMemberRole.INTERVIEWER;
                        model.addAttribute("companyRole", role);
                        model.addAttribute("companyRoleLabel", role == null ? "" : role.getLabel());
                        model.addAttribute("canRecruit", owner || recruiter);
                        model.addAttribute("canViewCandidates", owner || recruiter || interviewer);
                        model.addAttribute("canEvaluateCandidates", owner || recruiter || interviewer);
                        model.addAttribute("canManageInterviews", owner || recruiter);
                        model.addAttribute("canManageMembers", owner);
                        model.addAttribute("canViewAnalytics", owner || recruiter);
                    });
        }
    }
}
