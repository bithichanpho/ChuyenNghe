package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.common.legal.LegalConsentVersions;
import vn.chuyennghe.event.CandidateAccountLockedEvent;
import vn.chuyennghe.dto.request.AccountProfileRequest;
import vn.chuyennghe.dto.request.ChangePasswordRequest;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.security.AuthRateLimitService;
import vn.chuyennghe.validation.ValidationPolicies;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    private final IUserRepository userRepository;
    private final ICandidateProfileRepository candidateProfileRepository;
    private final ICompanyRepository companyRepository;
    private final IJobRepository jobRepository;
    private final IInterviewRepository interviewRepository;
    private final PasswordEncoder passwordEncoder;
    private final CompanyService companyService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final EmailVerificationService emailVerificationService;
    private final AuthRateLimitService authRateLimitService;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public User findByEmail(String email) {
        return userRepository.findByEmail(ValidationPolicies.normalizeEmail(email))
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy tài khoản: " + email));
    }
    public User findByEmailOrNull(String email) { return email == null ? null : userRepository.findByEmail(ValidationPolicies.normalizeEmail(email)).orElse(null); }

    @Transactional
    public User register(RegisterRequest form) {
        String email = ValidationPolicies.normalizeEmail(form.getEmail());
        if (userRepository.existsByEmail(email)) throw new FieldValidationException("email", "Email này đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.");
        if (!form.isPasswordConfirmed()) throw new FieldValidationException("confirmPassword", "Mật khẩu nhập lại chưa khớp.");
        Role role = form.getRole() == Role.EMPLOYER ? Role.EMPLOYER : Role.CANDIDATE;
        User user = new User(email, passwordEncoder.encode(form.getPassword()), form.getFullName().trim(), role);
        user.setCreatedAt(LocalDateTime.now(clock));
        user.setEmailVerified(false);
        user.setTermsAcceptedAt(LocalDateTime.now(clock));
        user.setTermsVersion(LegalConsentVersions.TERMS);
        user.setPrivacyVersion(LegalConsentVersions.PRIVACY);
        if (role == Role.EMPLOYER) {
            user.setStatus(UserStatus.PENDING_VERIFICATION);
            user.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
            user.setCompanyMemberRole(null);
            if (form.getCompanyName() != null && !form.getCompanyName().isBlank()) {
                var existing = companyService.findByName(form.getCompanyName().trim());
                if (existing.isPresent()) {
                    if (existing.get().getOwner() == null) {
                        throw new BadRequestException("Công ty đã tồn tại nhưng chưa có chủ sở hữu hợp lệ. Hãy liên hệ quản trị viên.");
                    }
                    user.setCompany(existing.get());
                    user.setCompanyMembershipStatus(CompanyMembershipStatus.PENDING);
                    user.setCompanyMemberRole(null);
                    userRepository.save(user);
                } else {
                    userRepository.save(user);
                    Company company = companyService.createForEmployer(user, form.getCompanyName(), form.getCompanySector(), null, "Việt Nam", null, null);
                    user.setCompany(company);
                    user.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
                    user.setCompanyMemberRole(CompanyMemberRole.OWNER);
                }
            } else {
                userRepository.save(user);
            }
        } else {
            user.setStatus(UserStatus.ACTIVE);
            user.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
            userRepository.save(user);
        }
        if (role == Role.CANDIDATE) {
            CandidateProfile profile = new CandidateProfile(user);
            profile.setOnboardingCompleted(false);
            candidateProfileRepository.save(profile);
        }
        emailVerificationService.issueAndSend(user);
        return user;
    }

    @Transactional
    public void updateBasicProfile(User user, AccountProfileRequest form) {
        if (user == null) throw new BadRequestException("Không xác định được tài khoản.");
        String fullName = form.getFullName() == null ? "" : form.getFullName().trim();
        if (fullName.isBlank()) throw new BadRequestException("Vui lòng nhập họ và tên.");
        if (fullName.length() > 120) throw new BadRequestException("Họ tên không được vượt quá 120 ký tự.");
        user.setFullName(fullName);
        userRepository.save(user);
        auditLogService.record(user, "UPDATE_PROFILE", "USER", user.getId(), null, fullName, "Cập nhật thông tin cá nhân");
    }

    @Transactional
    public void changePassword(User user, ChangePasswordRequest form) {
        if (user == null) throw new BadRequestException("Không xác định được tài khoản.");
        if (!passwordEncoder.matches(form.getCurrentPassword(), user.getPassword())) {
            throw new FieldValidationException("currentPassword", "Mật khẩu hiện tại không đúng.");
        }
        if (passwordEncoder.matches(form.getPassword(), user.getPassword())) {
            throw new FieldValidationException("password", "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }
        user.setPassword(passwordEncoder.encode(form.getPassword()));
        user.setSecurityVersion(user.getSecurityVersion() + 1);
        userRepository.save(user);
        auditLogService.record(user, "CHANGE_PASSWORD", "USER", user.getId(), null, null, "Đổi mật khẩu");
    }

    @Transactional
    public void updateAvatar(User user, MultipartFile file) {
        if (user == null) throw new BadRequestException("Không xác định được tài khoản.");
        FileStorageService.StoredFile stored = fileStorageService.storeAvatar(file);
        String old = user.getAvatarStoredPath();
        user.setAvatarStoredPath(stored.storedPath());
        userRepository.save(user);
        if (old != null && !old.isBlank() && !old.equals(stored.storedPath())) {
            fileStorageService.deleteAfterCommit(old);
        }
        auditLogService.record(user, "UPDATE_AVATAR", "USER", user.getId(), null, stored.originalName(), "Cập nhật ảnh đại diện");
    }

    @Transactional
    public void resendVerification(String email) {
        if (email == null || email.isBlank()) return;
        if (!authRateLimitService.allowVerificationResend(email)) throw new BadRequestException("Bạn đã yêu cầu gửi lại quá nhanh. Vui lòng chờ khoảng 1 phút.");
        User user = findByEmailOrNull(email);
        if (user == null || user.isEmailVerified()) return;
        emailVerificationService.issueAndSend(user);
    }

    public Page<User> searchAccounts(String q, Role role, UserStatus status, Pageable pageable) {
        return userRepository.searchAccounts(q == null ? null : q.trim(), role, status, pageable);
    }

    /** Read model nội bộ để Admin kiểm tra Employer cùng Company trước khi xác minh. */
    public User findEmployerForAdmin(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản #" + userId));
        if (!user.isEmployer()) {
            throw new ResourceNotFoundException("Tài khoản #" + userId + " không phải nhà tuyển dụng.");
        }
        return user;
    }

    /** Danh sách nhân sự hợp lệ để phân công phỏng vấn trong công ty. */
    public List<User> activeInterviewers(Long companyId) {
        if (companyId == null) return List.of();
        return userRepository.findActiveInterviewers(
                companyId,
                List.of(CompanyMembershipStatus.OWNER, CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.OWNER, CompanyMemberRole.RECRUITER, CompanyMemberRole.INTERVIEWER),
                UserStatus.ACTIVE);
    }

    /** Kiểm tra interviewer có thực sự thuộc cùng công ty và đang hoạt động hay không. */
    public User requireActiveInterviewer(User scheduler, Long interviewerUserId) {
        assertCanManageInterviews(scheduler);
        if (interviewerUserId == null || scheduler.getCompany() == null || scheduler.getCompany().getId() == null) {
            throw new BadRequestException("Vui lòng chọn người phỏng vấn.");
        }
        User interviewer = userRepository.findByIdForUpdate(interviewerUserId)
                .orElseThrow(() -> new BadRequestException("Người phỏng vấn không tồn tại."));
        Long companyId = scheduler.getCompany().getId();
        CompanyMemberRole role = interviewer.getEffectiveCompanyMemberRole();
        boolean sameCompany = interviewer.getCompany() != null && companyId.equals(interviewer.getCompany().getId());
        boolean validMembership = interviewer.getCompanyMembershipStatus() == CompanyMembershipStatus.OWNER
                || interviewer.getCompanyMembershipStatus() == CompanyMembershipStatus.ACTIVE;
        boolean validRole = role == CompanyMemberRole.OWNER
                || role == CompanyMemberRole.RECRUITER
                || role == CompanyMemberRole.INTERVIEWER;
        if (!sameCompany || !interviewer.isEmployer() || interviewer.getStatus() != UserStatus.ACTIVE
                || !interviewer.isEmailVerified() || !validMembership || !validRole) {
            throw new BadRequestException("Người phỏng vấn phải là thành viên đang hoạt động và thuộc cùng công ty.");
        }
        return interviewer;
    }

    @Transactional
    public void lockAccount(Long userId, Long actorId) {
        // Lock order cho company membership/recruitment responsibility: Company -> User.
        // Điều này tránh deadlock với remove/transfer ownership cũng dùng cùng thứ tự.
        User snapshot = loadUser(userId);
        if (snapshot.getRole() == Role.ADMIN) throw new BadRequestException("Không thể tạm khoá tài khoản quản trị viên.");
        if (snapshot.getStatus() == UserStatus.LOCKED) throw new BadRequestException("Tài khoản đã ở trạng thái tạm khoá.");

        User replacement = null;
        Company lockedCompany = null;
        if (snapshot.isEmployer() && snapshot.getCompany() != null && snapshot.getCompany().getId() != null) {
            lockedCompany = companyRepository.findByIdForUpdate(snapshot.getCompany().getId())
                    .orElseThrow(() -> new BadRequestException("Không tìm thấy công ty của tài khoản."));
        }
        User target = loadUserForUpdate(userId);
        if (target.getRole() == Role.ADMIN) throw new BadRequestException("Không thể tạm khoá tài khoản quản trị viên.");
        if (target.getStatus() == UserStatus.LOCKED) throw new BadRequestException("Tài khoản đã ở trạng thái tạm khoá.");
        if (lockedCompany != null) {
            if (target.getCompany() == null || !lockedCompany.getId().equals(target.getCompany().getId())) {
                throw new BadRequestException("Thông tin công ty của tài khoản đã thay đổi. Vui lòng thử lại.");
            }
            replacement = prepareRecruitmentResponsibilityTransfer(target, lockedCompany);
        }

        UserStatus old = target.getStatus();
        target.setStatusBeforeLock(old);
        target.setStatus(UserStatus.LOCKED);
        if (target.isCandidate()) {
            // Xử lý pipeline tuyển dụng đồng bộ trong cùng transaction với việc khóa tài khoản.
            // Listener sẽ kết thúc các application đang mở, huỷ lịch/offer đang chờ và báo tuyển dụng.
            eventPublisher.publishEvent(new CandidateAccountLockedEvent(target.getId(), actorId));
        }
        auditLogService.record(actorId == null ? null : userRepository.findById(actorId).orElse(null),
                "LOCK_ACCOUNT", "USER", target.getId(), old.name(), UserStatus.LOCKED.name(),
                replacement == null ? null : "Đã chuyển trách nhiệm tuyển dụng cho " + replacement.getFullName());
        notificationService.notify(target, NotificationType.ACCOUNT, "Tài khoản đã bị tạm khoá",
                "Tài khoản của bạn đã bị quản trị viên tạm khoá.", "/login");
        if (replacement != null) {
            notificationService.notify(replacement, NotificationType.ACCOUNT,
                    "Bạn tiếp nhận trách nhiệm tuyển dụng",
                    "Hệ thống đã chuyển các tin và lịch tuyển dụng đang hoạt động của " + target.getFullName() + " cho bạn vì tài khoản này bị khoá.",
                    "/employer/dashboard");
        }
    }
    @Transactional public void unlockAccount(Long userId) { unlockAccount(userId, null); }
    @Transactional public void unlockAccount(Long userId, Long actorId) {
        User target = loadUser(userId);
        if (target.getStatus() != UserStatus.LOCKED) throw new BadRequestException("Tài khoản không ở trạng thái tạm khoá.");
        UserStatus restore = target.getStatusBeforeLock();
        if (restore == null || restore == UserStatus.LOCKED) {
            if (target.isCandidate() && target.isEmailVerified()) {
                restore = UserStatus.ACTIVE;
            } else if (target.isEmployer()
                    && target.isEmailVerified()
                    && target.getCompany() != null
                    && target.getCompany().isVerified()
                    && (target.getCompanyMembershipStatus() == CompanyMembershipStatus.OWNER
                        || target.getCompanyMembershipStatus() == CompanyMembershipStatus.ACTIVE)) {
                restore = UserStatus.ACTIVE;
            } else {
                restore = UserStatus.PENDING_VERIFICATION;
            }
        }
        target.setStatus(restore); target.setStatusBeforeLock(null);
        auditLogService.record(actorId == null ? null : userRepository.findById(actorId).orElse(null), "UNLOCK_ACCOUNT", "USER", target.getId(), UserStatus.LOCKED.name(), restore.name(), null);
        notificationService.notify(target, NotificationType.ACCOUNT, "Tài khoản đã được mở khoá", "Tài khoản của bạn đã được quản trị viên mở khoá.", "/login");
    }

    @Transactional public void verifyAccount(Long userId) { verifyAccount(userId, null); }
    @Transactional
    public void verifyAccount(Long userId, Long actorId) {
        User target = loadUser(userId);
        VerificationEligibility eligibility = verificationEligibility(target);
        if (!eligibility.canVerify()) throw new BadRequestException(eligibility.reason());
        if (target.getCompanyMembershipStatus() == CompanyMembershipStatus.OWNER) target.getCompany().setVerified(true);
        target.setStatus(UserStatus.ACTIVE);
        auditLogService.record(actorId == null ? null : userRepository.findById(actorId).orElse(null), "VERIFY_EMPLOYER", "USER", target.getId(), UserStatus.PENDING_VERIFICATION.name(), UserStatus.ACTIVE.name(), "Công ty " + target.getCompany().getName());
        notificationService.notify(target, NotificationType.ACCOUNT, "Tài khoản đã được xác minh", "Tài khoản nhà tuyển dụng của bạn đã được xác minh và đủ điều kiện quản lý tuyển dụng.", "/employer/dashboard");
    }

    /** Cùng một nguồn rule cho backend verify và trạng thái nút trên Admin Account Detail. */
    public VerificationEligibility verificationEligibility(User target) {
        if (target == null || !target.isEmployer()) return new VerificationEligibility(false, "Chỉ nhà tuyển dụng mới cần xác minh.");
        if (target.getStatus() != UserStatus.PENDING_VERIFICATION) return new VerificationEligibility(false, "Tài khoản này không ở trạng thái chờ xác minh.");
        if (!target.isEmailVerified()) return new VerificationEligibility(false, "Email nhà tuyển dụng chưa được xác minh.");
        if (target.getCompany() == null) return new VerificationEligibility(false, "Tài khoản chưa gắn với công ty.");
        if (target.getCompanyMembershipStatus() == CompanyMembershipStatus.PENDING
                || target.getCompanyMembershipStatus() == CompanyMembershipStatus.REJECTED) {
            return new VerificationEligibility(false, "Thành viên công ty chưa được chủ công ty phê duyệt.");
        }
        if (target.getCompanyMembershipStatus() == CompanyMembershipStatus.NONE) {
            return new VerificationEligibility(false, "Tài khoản chưa hoàn tất việc tham gia hoặc tạo công ty.");
        }
        if (target.getCompanyMembershipStatus() != CompanyMembershipStatus.OWNER && !target.getCompany().isVerified()) {
            return new VerificationEligibility(false, "Công ty chưa được admin xác minh thông qua chủ công ty.");
        }
        return new VerificationEligibility(true, null);
    }

    public record VerificationEligibility(boolean canVerify, String reason) {}

    @Transactional
    public void attachCompany(User user, Long companyId) {
        if (!user.isEmployer() || user.getCompany() != null) throw new BadRequestException("Tài khoản không thể gắn thêm công ty.");
        if (!user.isEmailVerified()) throw new BadRequestException("Vui lòng xác minh email trước khi gửi yêu cầu tham gia công ty.");
        Company company = companyService.findById(companyId);
        if (company.getOwner() == null) throw new BadRequestException("Công ty này chưa có chủ công ty; hãy liên hệ quản trị viên.");
        user.setCompany(company); user.setCompanyMembershipStatus(CompanyMembershipStatus.PENDING); user.setStatus(UserStatus.PENDING_VERIFICATION); userRepository.save(user);
        notificationService.notify(company.getOwner(), NotificationType.ACCOUNT, "Yêu cầu tham gia công ty", user.getFullName() + " muốn tham gia công ty của bạn.", "/employer/company");
        auditLogService.record(user, "REQUEST_COMPANY_MEMBERSHIP", "COMPANY", company.getId(), null, company.getName(), "Gửi yêu cầu tham gia");
    }

    @Transactional
    public void createCompanyFor(User user, String name, String sector, String sizeLabel, String location, String foundedYear, String about) {
        if (!user.isEmployer() || user.getCompany() != null) throw new BadRequestException("Tài khoản đã gắn với công ty hiện tại.");
        if (!user.isEmailVerified()) throw new BadRequestException("Vui lòng xác minh email trước khi tạo công ty.");
        Company company = companyService.createForEmployer(user, name, sector, sizeLabel, location, foundedYear, about);
        user.setCompany(company);
        user.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        user.setCompanyMemberRole(CompanyMemberRole.OWNER);
        user.setStatus(UserStatus.PENDING_VERIFICATION);
        userRepository.save(user);
    }

    @Transactional
    public void approveCompanyMember(User owner, Long memberId) {
        assertOwner(owner);
        User member = loadUser(memberId);
        if (!member.isEmailVerified()) throw new BadRequestException("Thành viên phải xác minh email trước khi yêu cầu có thể được xử lý.");
        if (member.getCompany() == null || !member.getCompany().getId().equals(owner.getCompany().getId()) || member.getCompanyMembershipStatus() != CompanyMembershipStatus.PENDING)
            throw new BadRequestException("Yêu cầu tham gia không hợp lệ.");
        member.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        member.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
        notificationService.notify(member, NotificationType.ACCOUNT, "Yêu cầu tham gia được chấp thuận", "Bạn đã được chủ công ty phê duyệt. Tiếp theo hãy chờ admin xác minh tài khoản.", "/employer/dashboard");
        auditLogService.recordForCompany(owner, owner.getCompany().getId(), "APPROVE_COMPANY_MEMBER", "USER", member.getId(), CompanyMembershipStatus.PENDING.name(), CompanyMembershipStatus.ACTIVE.name(), owner.getCompany().getName());
    }
    @Transactional
    public void rejectCompanyMember(User owner, Long memberId) {
        assertOwner(owner);
        User member = loadUser(memberId);
        if (!member.isEmailVerified()) throw new BadRequestException("Thành viên phải xác minh email trước khi yêu cầu có thể được xử lý.");
        if (member.getCompany() == null || !member.getCompany().getId().equals(owner.getCompany().getId()) || member.getCompanyMembershipStatus() != CompanyMembershipStatus.PENDING)
            throw new BadRequestException("Yêu cầu tham gia không hợp lệ.");
        member.setCompanyMembershipStatus(CompanyMembershipStatus.REJECTED);
        member.setCompanyMemberRole(null);
        member.setCompany(null);
        notificationService.notify(member, NotificationType.ACCOUNT, "Yêu cầu tham gia bị từ chối", "Chủ công ty đã từ chối yêu cầu tham gia của bạn.", "/employer/company");
        auditLogService.recordForCompany(owner, owner.getCompany().getId(), "REJECT_COMPANY_MEMBER", "USER", member.getId(), CompanyMembershipStatus.PENDING.name(), CompanyMembershipStatus.REJECTED.name(), owner.getCompany().getName());
    }

    public List<User> pendingMembers(User owner) { assertOwner(owner); return userRepository.findByCompanyIdAndCompanyMembershipStatusAndEmailVerifiedTrueOrderByCreatedAtAsc(owner.getCompany().getId(), CompanyMembershipStatus.PENDING); }

    public boolean canAccessEmployerOperations(User user) {
        if (user == null || !user.isEmployer() || !user.isEmailVerified() || user.getStatus() != UserStatus.ACTIVE
                || user.getCompany() == null || !user.getCompany().isVerified()) return false;
        return user.getCompanyMembershipStatus() == CompanyMembershipStatus.OWNER
                || user.getCompanyMembershipStatus() == CompanyMembershipStatus.ACTIVE;
    }

    public List<User> activeMembers(User owner) {
        assertCanViewCandidates(owner);
        return userRepository.findByCompanyIdAndCompanyMembershipStatusInOrderByFullNameAsc(
                owner.getCompany().getId(), List.of(CompanyMembershipStatus.OWNER, CompanyMembershipStatus.ACTIVE));
    }

    /** Danh sách Recruiter đang hoạt động có thể nhận quyền chủ công ty. */
    public List<User> activeRecruitmentOwners(User owner) {
        assertOwner(owner);
        return userRepository.findActiveCompanyStaffForReplacement(
                owner.getCompany().getId(), owner.getId(),
                List.of(CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.RECRUITER));
    }

    /** Kiểm tra nền tảng chung: tài khoản đã xác minh, hoạt động, thuộc công ty hợp lệ. */
    private void assertCompanyMemberBase(User employer) {
        if (employer == null || !employer.isEmployer()) throw new BadRequestException("Chỉ tài khoản nhà tuyển dụng mới được thao tác.");
        if (!employer.isEmailVerified()) throw new BadRequestException("Hãy xác minh email trước khi sử dụng chức năng tuyển dụng.");
        if (employer.getStatus() != UserStatus.ACTIVE) throw new BadRequestException("Tài khoản nhà tuyển dụng chưa được admin xác minh.");
        if (employer.getCompany() == null || !employer.getCompany().isVerified()) throw new BadRequestException("Công ty chưa được xác minh.");
        if (employer.getCompanyMembershipStatus() != CompanyMembershipStatus.OWNER
                && employer.getCompanyMembershipStatus() != CompanyMembershipStatus.ACTIVE) {
            throw new BadRequestException("Bạn chưa được chủ công ty phê duyệt quyền tham gia.");
        }
    }

    /**
     * Quyền tuyển dụng tổng quát: OWNER và RECRUITER. Giữ tên cũ để không phá vỡ
     * các service nghiệp vụ hiện tại. INTERVIEWER chỉ có quyền xem/đánh giá phỏng vấn.
     */
    public void assertCanManageCompany(User employer) {
        assertCompanyMemberBase(employer);
        CompanyMemberRole role = effectiveRole(employer);
        if (role != CompanyMemberRole.OWNER && role != CompanyMemberRole.RECRUITER) {
            throw new BadRequestException("Vai trò Interviewer chỉ được xem hồ sơ/phỏng vấn và gửi đánh giá.");
        }
    }

    public void assertCanViewCandidates(User employer) {
        assertCompanyMemberBase(employer);
        CompanyMemberRole role = effectiveRole(employer);
        if (role != CompanyMemberRole.OWNER && role != CompanyMemberRole.RECRUITER && role != CompanyMemberRole.INTERVIEWER) {
            throw new BadRequestException("Bạn không có quyền xem hồ sơ ứng viên.");
        }
    }

    public void assertCanEvaluateCandidates(User employer) {
        assertCanViewCandidates(employer);
    }

    /** OWNER/RECRUITER/INTERVIEWER được xem lịch; chỉ OWNER/RECRUITER mới được thay đổi lịch. */
    public void assertCanViewInterviews(User employer) {
        assertCanViewCandidates(employer);
    }

    public void assertCanManageInterviews(User employer) {
        assertCanManageCompany(employer);
    }

    public void assertCanManageMembers(User employer) {
        assertCompanyMemberBase(employer);
        if (effectiveRole(employer) != CompanyMemberRole.OWNER
                || employer.getCompany().getOwner() == null
                || !employer.getCompany().getOwner().getId().equals(employer.getId())) {
            throw new BadRequestException("Chức năng quản lý thành viên chỉ dành cho chủ công ty.");
        }
    }

    public void assertCanViewAnalytics(User employer) {
        assertCompanyMemberBase(employer);
        CompanyMemberRole role = effectiveRole(employer);
        if (role != CompanyMemberRole.OWNER && role != CompanyMemberRole.RECRUITER) {
            throw new BadRequestException("Chỉ chủ công ty và Recruiter được xem báo cáo tuyển dụng.");
        }
    }

    public CompanyMemberRole effectiveRole(User employer) {
        if (employer == null) return null;
        return employer.getEffectiveCompanyMemberRole();
    }

    public void assertOwner(User employer) {
        assertCanManageMembers(employer);
    }

    @Transactional
    public void transferCompanyOwnership(User owner, Long newOwnerId) {
        assertOwner(owner);
        if (newOwnerId == null || owner.getId().equals(newOwnerId)) {
            throw new BadRequestException("Vui lòng chọn một Recruiter khác để chuyển quyền chủ công ty.");
        }
        Company company = companyRepository.findByIdForUpdate(owner.getCompany().getId())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy công ty."));
        User target = userRepository.findByIdForUpdate(newOwnerId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy thành viên được chọn."));
        if (target.getCompany() == null || !company.getId().equals(target.getCompany().getId())
                || target.getRole() != Role.EMPLOYER
                || target.getStatus() != UserStatus.ACTIVE
                || !target.isEmailVerified()
                || target.getCompanyMembershipStatus() != CompanyMembershipStatus.ACTIVE
                || target.getEffectiveCompanyMemberRole() != CompanyMemberRole.RECRUITER) {
            throw new BadRequestException("Chỉ có thể chuyển quyền chủ công ty cho Recruiter đang hoạt động và đã xác minh.");
        }

        User currentOwner = userRepository.findByIdForUpdate(owner.getId())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy chủ công ty hiện tại."));
        if (currentOwner.getStatus() != UserStatus.ACTIVE
                || currentOwner.getCompanyMembershipStatus() != CompanyMembershipStatus.OWNER
                || currentOwner.getEffectiveCompanyMemberRole() != CompanyMemberRole.OWNER) {
            throw new BadRequestException("Chủ công ty hiện tại không còn đủ điều kiện để chuyển quyền.");
        }

        company.setOwner(target);
        target.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        target.setCompanyMemberRole(CompanyMemberRole.OWNER);
        currentOwner.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        currentOwner.setCompanyMemberRole(CompanyMemberRole.RECRUITER);

        auditLogService.record(currentOwner, "TRANSFER_COMPANY_OWNERSHIP", "COMPANY", company.getId(),
                currentOwner.getFullName(), target.getFullName(), "Chuyển quyền chủ công ty chủ động.");
        notificationService.notify(target, NotificationType.ACCOUNT,
                "Bạn đã trở thành chủ công ty",
                "Bạn hiện là chủ công ty “" + company.getName() + "”. Bạn có toàn quyền quản lý thành viên và hồ sơ công ty.",
                "/employer/company");
        notificationService.notify(currentOwner, NotificationType.ACCOUNT,
                "Đã chuyển quyền chủ công ty",
                "Bạn đã chuyển quyền chủ công ty “" + company.getName() + "” cho " + target.getFullName() + ". Bạn vẫn là Recruiter của công ty.",
                "/employer/company");
    }

    @Transactional
    public void changeCompanyMemberRole(User owner, Long memberId, CompanyMemberRole newRole) {
        assertCanManageMembers(owner);
        if (newRole == null || newRole == CompanyMemberRole.OWNER) {
            throw new BadRequestException("Vai trò của thành viên chỉ có thể là Recruiter hoặc Interviewer.");
        }
        Company company = companyRepository.findByIdForUpdate(owner.getCompany().getId())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy công ty."));
        User member = loadUserForUpdate(memberId);
        if (member.getId().equals(owner.getId())
                || member.getCompany() == null
                || !company.getId().equals(member.getCompany().getId())
                || member.getCompanyMembershipStatus() != CompanyMembershipStatus.ACTIVE) {
            throw new BadRequestException("Thành viên không hợp lệ hoặc chưa ở trạng thái hoạt động.");
        }
        CompanyMemberRole old = member.getEffectiveCompanyMemberRole();
        if (old == CompanyMemberRole.OWNER) throw new BadRequestException("Không thể đổi quyền của chủ công ty.");
        if (old == CompanyMemberRole.RECRUITER && newRole == CompanyMemberRole.INTERVIEWER) {
            List<Job> ownedJobs = jobRepository.findByCreatedById(member.getId());
            if (!ownedJobs.isEmpty()) {
                User replacement = activeRecruitmentOwner(company, member);
                if (replacement == null) {
                    throw new BadRequestException("Không thể hạ vai trò Recruiter vì thành viên này đang phụ trách tin tuyển dụng và chưa có người thay thế.");
                }
                for (Job job : ownedJobs) {
                    job.setCreatedBy(replacement);
                    auditLogService.record(owner, "REASSIGN_JOB_ON_ROLE_CHANGE", "JOB", job.getId(),
                            member.getFullName(), replacement.getFullName(), "Recruiter được chuyển sang vai trò Interviewer");
                }
            }
        }
        member.setCompanyMemberRole(newRole);
        auditLogService.recordForCompany(owner, company.getId(), "CHANGE_COMPANY_MEMBER_ROLE", "USER", member.getId(),
                old == null ? null : old.name(), newRole.name(), owner.getCompany().getName());
        notificationService.notify(member, NotificationType.ACCOUNT,
                "Quyền trong công ty đã được cập nhật",
                "Bạn hiện có vai trò " + newRole.getLabel() + " tại “" + owner.getCompany().getName() + "”.",
                "/employer/dashboard");
    }

    @Transactional
    public void removeCompanyMember(User owner, Long memberId) {
        assertCanManageMembers(owner);
        Company company = companyRepository.findByIdForUpdate(owner.getCompany().getId())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy công ty."));
        User member = loadUserForUpdate(memberId);
        if (member.getId().equals(owner.getId()) || member.getCompany() == null
                || !company.getId().equals(member.getCompany().getId())
                || member.getCompanyMembershipStatus() != CompanyMembershipStatus.ACTIVE) {
            throw new BadRequestException("Không thể xoá thành viên này khỏi công ty.");
        }
        reassignRecruitmentArtifacts(member, company, owner);
        CompanyMemberRole old = member.getEffectiveCompanyMemberRole();
        member.setCompany(null);
        member.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
        member.setCompanyMemberRole(null);
        auditLogService.recordForCompany(owner, company.getId(), "REMOVE_COMPANY_MEMBER", "USER", member.getId(),
                old == null ? null : old.name(), CompanyMembershipStatus.NONE.name(), company.getName());
        notificationService.notify(member, NotificationType.ACCOUNT,
                "Bạn đã rời khỏi công ty",
                "Chủ công ty đã xoá quyền thành viên của bạn tại “" + company.getName() + "”. Các công việc tuyển dụng đang phụ trách đã được chuyển cho thành viên khác.",
                "/employer/company");
    }

    /**
     * Chuyển giao các artifact tuyển dụng trước khi member bị khoá/tách khỏi company.
     * Interview đã COMPLETED được giữ nguyên người đánh giá; chỉ lịch tương lai được chuyển.
     */
    private User prepareRecruitmentResponsibilityTransfer(User target, Company lockedCompany) {
        User replacement;
        boolean ownerTarget = target.getEffectiveCompanyMemberRole() == CompanyMemberRole.OWNER
                || (lockedCompany.getOwner() != null && target.getId().equals(lockedCompany.getOwner().getId()));
        if (ownerTarget) {
            // Quyền OWNER chỉ được tự động chuyển cho Recruiter đang ACTIVE.
            // Interviewer không bị nâng quyền đột ngột chỉ vì owner bị khoá.
            replacement = selectOwnerReplacement(target, lockedCompany);
            if (replacement == null) {
                throw new BadRequestException("Không thể khoá chủ công ty khi chưa có Recruiter đang hoạt động để tiếp nhận quyền sở hữu.");
            }
            lockedCompany.setOwner(replacement);
            replacement.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
            replacement.setCompanyMemberRole(CompanyMemberRole.OWNER);
            target.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
            target.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
            auditLogService.record(null, "AUTO_TRANSFER_COMPANY_OWNERSHIP", "COMPANY", lockedCompany.getId(),
                    target.getFullName(), replacement.getFullName(), "Chuyển owner trước khi khoá tài khoản owner hiện tại");
        } else {
            replacement = activeRecruitmentOwner(lockedCompany, target);
        }
        reassignRecruitmentArtifacts(target, lockedCompany, replacement);
        return replacement;
    }

    private User activeRecruitmentOwner(Company company, User excluded) {
        if (company.getOwner() != null
                && company.getOwner().getId() != null
                && (excluded == null || !company.getOwner().getId().equals(excluded.getId()))
                && company.getOwner().getStatus() == UserStatus.ACTIVE) {
            return company.getOwner();
        }
        return selectReplacementStaff(excluded, company);
    }

    private User selectOwnerReplacement(User excluded, Company company) {
        if (company == null || company.getId() == null) return null;
        List<User> staff = userRepository.findActiveCompanyStaffForReplacement(
                company.getId(), excluded == null ? -1L : excluded.getId(),
                List.of(CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.RECRUITER));
        return staff.isEmpty() ? null : staff.get(0);
    }

    private User selectReplacementStaff(User excluded, Company company) {
        if (company == null || company.getId() == null) return null;
        List<User> staff = userRepository.findActiveCompanyStaffForReplacement(
                company.getId(), excluded == null ? -1L : excluded.getId(),
                List.of(CompanyMembershipStatus.OWNER, CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.RECRUITER, CompanyMemberRole.INTERVIEWER, CompanyMemberRole.OWNER));
        return staff.isEmpty() ? null : staff.get(0);
    }

    private void reassignRecruitmentArtifacts(User target, Company company, User preferredReplacement) {
        if (target == null || company == null || company.getId() == null) return;
        User jobReplacement = preferredReplacement;
        if (jobReplacement == null || jobReplacement.getId().equals(target.getId())
                || jobReplacement.getStatus() != UserStatus.ACTIVE
                || jobReplacement.getCompany() == null
                || !company.getId().equals(jobReplacement.getCompany().getId())) {
            jobReplacement = activeRecruitmentOwner(company, target);
        }
        List<Job> ownedJobs = jobRepository.findByCreatedById(target.getId());
        if (!ownedJobs.isEmpty() && jobReplacement == null) {
            throw new BadRequestException("Không thể thay đổi thành viên vì người này vẫn là người phụ trách tin tuyển dụng và chưa có nhân sự thay thế.");
        }
        if (jobReplacement != null) {
            for (Job job : ownedJobs) {
                job.setCreatedBy(jobReplacement);
                auditLogService.record(null, "REASSIGN_JOB_CREATOR", "JOB", job.getId(),
                        target.getFullName(), jobReplacement.getFullName(), "Creator không còn đủ điều kiện quản lý tuyển dụng");
            }
        }

        List<InterviewStatus> activeStatuses = List.of(InterviewStatus.SCHEDULED, InterviewStatus.CONFIRMED);
        for (Interview interview : interviewRepository.findByInterviewerUserIdAndStatusInOrderByScheduledAtAsc(target.getId(), activeStatuses)) {
            User interviewerReplacement = findAvailableInterviewer(company, target, interview);
            if (interviewerReplacement == null) {
                interview.setStatus(InterviewStatus.CANCELLED);
                interview.setResult("Người phỏng vấn đã không còn hoạt động nên lịch được huỷ để chờ sắp xếp lại.");
                interview.setUpdatedAt(LocalDateTime.now(clock));
                notificationService.interview(interview.getApplication(), interview,
                        "Lịch " + interview.getDisplayTitle() + " đã được huỷ vì người phỏng vấn không còn hoạt động. Nhà tuyển dụng sẽ sắp xếp lịch mới.");
                auditLogService.record(null, "CANCEL_INTERVIEW_INACTIVE_INTERVIEWER", "INTERVIEW", interview.getId(),
                        target.getFullName(), InterviewStatus.CANCELLED.name(), "Không có interviewer thay thế không trùng lịch");
            } else {
                interview.setInterviewerUser(interviewerReplacement);
                interview.setInterviewer(interviewerReplacement.getFullName());
                interview.setUpdatedAt(LocalDateTime.now(clock));
                notificationService.interview(interview.getApplication(), interview,
                        "Lịch " + interview.getDisplayTitle() + " vẫn được giữ nguyên nhưng người phỏng vấn đã được chuyển sang " + interviewerReplacement.getFullName() + ".");
                auditLogService.record(null, "REASSIGN_INTERVIEWER", "INTERVIEW", interview.getId(),
                        target.getFullName(), interviewerReplacement.getFullName(), "Interviewer cũ không còn hoạt động");
            }
        }
    }

    private User findAvailableInterviewer(Company company, User excluded, Interview interview) {
        List<User> candidates = userRepository.findActiveCompanyStaffForReplacement(
                company.getId(), excluded == null ? -1L : excluded.getId(),
                List.of(CompanyMembershipStatus.OWNER, CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.INTERVIEWER, CompanyMemberRole.RECRUITER, CompanyMemberRole.OWNER));
        for (User candidate : candidates) {
            if (hasInterviewConflict(candidate, interview)) continue;
            return candidate;
        }
        return null;
    }

    private boolean hasInterviewConflict(User candidate, Interview interview) {
        if (candidate == null || interview == null || interview.getScheduledAt() == null) return true;
        int duration = Math.max(30, Math.min(120, interview.getDurationMinutes()));
        java.time.LocalDateTime start = interview.getScheduledAt();
        java.time.LocalDateTime end = start.plusMinutes(duration);
        for (Interview other : interviewRepository.findPotentialConflicts(candidate.getId(),
                List.of(InterviewStatus.SCHEDULED, InterviewStatus.CONFIRMED),
                start.minusMinutes(120), end)) {
            if (other.getId() != null && other.getId().equals(interview.getId())) continue;
            if (other.getScheduledAt() == null) continue;
            java.time.LocalDateTime otherEnd = other.getScheduledAt().plusMinutes(Math.max(30, Math.min(120, other.getDurationMinutes())));
            if (other.getScheduledAt().isBefore(end) && start.isBefore(otherEnd)) return true;
        }
        return false;
    }

    /**
     * Chọn người nhận thông báo tuyển dụng còn hoạt động. Ưu tiên creator hiện tại
     * nếu người đó vẫn là OWNER/RECRUITER, sau đó owner và cuối cùng là recruiter
     * đang hoạt động. Không gửi notification quản trị tuyển dụng cho INTERVIEWER.
     * Dùng để chống mất notification khi dữ liệu cũ vẫn trỏ creator đã rời công ty.
     */
    public User recruitmentNotificationRecipient(Company company, User preferred) {
        if (company == null || company.getId() == null) return null;
        if (isUsableRecruitmentStaff(preferred, company)) return preferred;
        User owner = company.getOwner();
        if (isUsableRecruitmentStaff(owner, company)) return owner;
        List<User> fallback = userRepository.findActiveCompanyStaffForReplacement(
                company.getId(), -1L,
                List.of(CompanyMembershipStatus.OWNER, CompanyMembershipStatus.ACTIVE),
                List.of(CompanyMemberRole.OWNER, CompanyMemberRole.RECRUITER));
        return fallback.isEmpty() ? null : fallback.get(0);
    }

    private boolean isUsableRecruitmentStaff(User user, Company company) {
        return user != null && user.getId() != null && user.isEmployer()
                && user.getStatus() == UserStatus.ACTIVE
                && user.isEmailVerified()
                && user.getCompany() != null && company.getId().equals(user.getCompany().getId())
                && (user.getCompanyMembershipStatus() == CompanyMembershipStatus.OWNER
                    || user.getCompanyMembershipStatus() == CompanyMembershipStatus.ACTIVE)
                && (user.getEffectiveCompanyMemberRole() == CompanyMemberRole.OWNER
                    || user.getEffectiveCompanyMemberRole() == CompanyMemberRole.RECRUITER);
    }

    public boolean needsCandidateOnboarding(User user) {
        if (user == null || !user.isCandidate()) return false;
        return candidateProfileRepository.findByUser(user).map(p -> !p.isOnboardingCompleted()).orElse(true);
    }
    public User findByIdOrNull(Long id) {
        return id == null ? null : userRepository.findById(id).orElse(null);
    }

    private User loadUserForUpdate(Long id) { return userRepository.findByIdForUpdate(id).orElseThrow(() -> new BadRequestException("Không tìm thấy tài khoản #" + id)); }
    private User loadUser(Long id) { return userRepository.findById(id).orElseThrow(() -> new BadRequestException("Không tìm thấy tài khoản #" + id)); }
    public long countByStatus(UserStatus status) { return userRepository.countByStatus(status); }
    public long countAll() { return userRepository.count(); }
}
