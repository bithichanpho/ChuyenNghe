package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;
import vn.chuyennghe.model.entity.AuditLog;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.UserService;
import vn.chuyennghe.service.AuditLogService;
import vn.chuyennghe.service.AdminReadService;
import vn.chuyennghe.service.FileStorageService;
import vn.chuyennghe.model.entity.CandidateProfile;

/** Khu vực quản trị viên với pagination ở các danh sách có thể tăng lớn. */
@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final JobService jobService;
    private final AuditLogService auditLogService;
    private final AdminReadService adminReadService;
    private final FileStorageService fileStorageService;

    private Role parseRole(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return Role.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); } catch (IllegalArgumentException ex) { return null; }
    }

    private UserStatus parseUserStatus(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return UserStatus.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); } catch (IllegalArgumentException ex) { return null; }
    }

    private int safePage(int page) { return Math.max(page, 0); }
    private int safeSize(int size) { return java.util.Set.of(10, 20, 50).contains(size) ? size : 10; }

    @GetMapping
    public String index(@RequestParam(required = false) String tab,
                        @RequestParam(required = false) String q,
                        @RequestParam(required = false) String role,
                        @RequestParam(required = false) String status,
                        @RequestParam(defaultValue = "0") int accountPage,
                        @RequestParam(defaultValue = "0") int jobPage,
                        @RequestParam(defaultValue = "0") int activeJobPage,
                        @RequestParam(defaultValue = "0") int auditPage,
                        @RequestParam(defaultValue = "10") int size,
                        Model model) {
        String activeTab = (tab == null || tab.isBlank()) ? "overview" : tab;
        if (!java.util.Set.of("overview", "accounts", "moderation", "audit").contains(activeTab)) activeTab = "overview";
        Role parsedRole = parseRole(role);
        UserStatus parsedStatus = parseUserStatus(status);
        int safeSize = safeSize(size);

        model.addAttribute("tab", activeTab);
        String normalizedQ = q == null ? null : q.trim();
        if (normalizedQ != null && normalizedQ.length() > 100) {
            model.addAttribute("qFilterError", "Từ khoá tìm kiếm không được vượt quá 100 ký tự.");
            normalizedQ = normalizedQ.substring(0, 100);
        }
        model.addAttribute("q", normalizedQ);
        model.addAttribute("fRole", parsedRole);
        model.addAttribute("fStatus", parsedStatus);
        if (role != null && !role.isBlank() && parsedRole == null) model.addAttribute("roleFilterError", "Vai trò lọc không hợp lệ.");
        if (status != null && !status.isBlank() && parsedStatus == null) model.addAttribute("statusFilterError", "Trạng thái lọc không hợp lệ.");
        model.addAttribute("roles", Role.values());
        model.addAttribute("userStatuses", UserStatus.values());

        Page<User> accounts = Page.empty();
        Page<Job> queue = Page.empty();
        Page<Job> activeJobs = Page.empty();
        Page<AuditLog> auditLogs = Page.empty();
        if ("accounts".equals(activeTab)) {
            accounts = userService.searchAccounts(normalizedQ, parsedRole, parsedStatus, PageRequest.of(safePage(accountPage), safeSize));
            if (accounts.getTotalPages() > 0 && accountPage >= accounts.getTotalPages()) {
                accounts = userService.searchAccounts(normalizedQ, parsedRole, parsedStatus, PageRequest.of(accounts.getTotalPages() - 1, safeSize));
            }
        } else if ("moderation".equals(activeTab)) {
            queue = jobService.pagePendingJobs(PageRequest.of(safePage(jobPage), safeSize));
            if (queue.getTotalPages() > 0 && jobPage >= queue.getTotalPages()) {
                queue = jobService.pagePendingJobs(PageRequest.of(queue.getTotalPages() - 1, safeSize));
            }
            activeJobs = jobService.pageActiveJobsForAdmin(PageRequest.of(safePage(activeJobPage), safeSize));
            if (activeJobs.getTotalPages() > 0 && activeJobPage >= activeJobs.getTotalPages()) {
                activeJobs = jobService.pageActiveJobsForAdmin(PageRequest.of(activeJobs.getTotalPages() - 1, safeSize));
            }
        } else if ("audit".equals(activeTab)) {
            auditLogs = auditLogService.page(PageRequest.of(safePage(auditPage), safeSize));
            if (auditLogs.getTotalPages() > 0 && auditPage >= auditLogs.getTotalPages()) {
                auditLogs = auditLogService.page(PageRequest.of(auditLogs.getTotalPages() - 1, safeSize));
            }
        }
        model.addAttribute("accounts", accounts);
        model.addAttribute("queue", queue);
        model.addAttribute("activeJobs", activeJobs);
        model.addAttribute("auditLogs", auditLogs);
        model.addAttribute("auditRows", adminReadService.decorateAudit(auditLogs));
        model.addAttribute("size", safeSize);

        model.addAttribute("totalUsers", userService.countAll());
        model.addAttribute("pendingUsers", userService.countByStatus(UserStatus.PENDING_VERIFICATION));
        model.addAttribute("lockedUsers", userService.countByStatus(UserStatus.LOCKED));
        model.addAttribute("activeJobCount", jobService.countPublicActive());
        model.addAttribute("pendingJobCount", jobService.countByStatus(JobStatus.PENDING_APPROVAL));
        return "admin/index";
    }

    @PostMapping("/accounts/{id}/lock")
    public String lockAccount(@PathVariable Long id, @RequestParam(required = false) String returnTo,
                              Authentication auth, RedirectAttributes ra) {
        try {
            User admin = userService.findByEmail(auth.getName());
            userService.lockAccount(id, admin.getId());
            ra.addFlashAttribute("success", "Đã tạm khoá tài khoản.");
        } catch (BadRequestException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return accountRedirect(id, returnTo);
    }

    @PostMapping("/accounts/{id}/unlock")
    public String unlockAccount(@PathVariable Long id, @RequestParam(required = false) String returnTo,
                                Authentication auth, RedirectAttributes ra) {
        try {
            User admin = userService.findByEmail(auth.getName());
            userService.unlockAccount(id, admin.getId());
            ra.addFlashAttribute("success", "Đã mở khoá tài khoản.");
        } catch (BadRequestException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return accountRedirect(id, returnTo);
    }

    @PostMapping("/accounts/{id}/verify")
    public String verifyAccount(@PathVariable Long id, @RequestParam(required = false) String returnTo,
                                Authentication auth, RedirectAttributes ra) {
        try {
            User admin = userService.findByEmail(auth.getName());
            userService.verifyAccount(id, admin.getId());
            ra.addFlashAttribute("success", "Đã xác minh tài khoản.");
        } catch (BadRequestException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return accountRedirect(id, returnTo);
    }

    @GetMapping("/accounts/{id}")
    public String accountDetail(@PathVariable Long id,
                                @RequestParam(defaultValue = "0") int applicationPage,
                                @RequestParam(defaultValue = "0") int accountJobPage,
                                @RequestParam(defaultValue = "0") int interviewPage,
                                @RequestParam(defaultValue = "0") int evaluationPage,
                                @RequestParam(defaultValue = "0") int activityPage,
                                Model model) {
        return renderAccountDetail(id, applicationPage, accountJobPage, interviewPage, evaluationPage, activityPage, model);
    }

    @GetMapping("/employers/{id}")
    public String employerDetail(@PathVariable Long id,
                                 @RequestParam(defaultValue = "0") int applicationPage,
                                 @RequestParam(defaultValue = "0") int accountJobPage,
                                 @RequestParam(defaultValue = "0") int interviewPage,
                                 @RequestParam(defaultValue = "0") int evaluationPage,
                                 @RequestParam(defaultValue = "0") int activityPage,
                                 Model model) {
        User employer = userService.findEmployerForAdmin(id);
        return renderAccountDetail(employer.getId(), applicationPage, accountJobPage, interviewPage, evaluationPage, activityPage, model);
    }

    @GetMapping("/companies/{id}")
    public String companyDetail(@PathVariable Long id,
                                @RequestParam(defaultValue = "0") int memberPage,
                                @RequestParam(defaultValue = "0") int jobPage,
                                @RequestParam(defaultValue = "0") int activityPage,
                                Model model) {
        AdminReadService.CompanyDetail detail = adminReadService.company(id,
                PageRequest.of(safePage(memberPage), 20), PageRequest.of(safePage(jobPage), 20),
                PageRequest.of(safePage(activityPage), 20));
        model.addAttribute("company", detail.company());
        model.addAttribute("members", detail.members());
        model.addAttribute("jobs", detail.jobs());
        model.addAttribute("auditLogs", detail.audit());
        model.addAttribute("auditRows", detail.auditRows());
        return "admin/company-detail";
    }

    @GetMapping("/accounts/{id}/cv")
    public ResponseEntity<Resource> downloadCandidateCv(@PathVariable Long id) {
        CandidateProfile profile = adminReadService.candidateProfileWithCv(id);
        Resource resource;
        try {
            resource = fileStorageService.load(profile.getCvStoredPath());
        } catch (BadRequestException ex) {
            throw new ResourceNotFoundException("CV hiện tại không còn tồn tại trên máy chủ.");
        }
        String original = profile.getCvOriginalName() == null ? "CV.pdf" : profile.getCvOriginalName();
        String filename = original.replace('\\', '_').replace('/', '_')
                .replaceAll("[\\x00-\\x1F\\x7F]", "_").trim();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(filename.isBlank() ? "CV.pdf" : filename, java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(resource);
    }

    @GetMapping("/jobs/{id}")
    public String jobDetail(@PathVariable Long id, Model model) {
        model.addAttribute("job", jobService.findForAdmin(id));
        return "admin/job-detail";
    }

    private String renderAccountDetail(Long id, int applicationPage, int accountJobPage,
                                       int interviewPage, int evaluationPage, int activityPage, Model model) {
        AdminReadService.AccountDetail detail = adminReadService.account(id,
                PageRequest.of(safePage(applicationPage), 20), PageRequest.of(safePage(accountJobPage), 20),
                PageRequest.of(safePage(interviewPage), 20), PageRequest.of(safePage(evaluationPage), 20),
                PageRequest.of(safePage(activityPage), 20));
        model.addAttribute("account", detail.account());
        model.addAttribute("profile", detail.profile());
        model.addAttribute("applications", detail.applications());
        model.addAttribute("applicationHistories", detail.applicationHistories());
        model.addAttribute("jobs", detail.jobs());
        model.addAttribute("interviews", detail.interviews());
        model.addAttribute("evaluations", detail.evaluations());
        model.addAttribute("auditLogs", detail.audit());
        model.addAttribute("auditRows", detail.auditRows());
        model.addAttribute("verification", detail.verification());
        return "admin/account-detail";
    }

    private String accountRedirect(Long id, String returnTo) {
        return "detail".equals(returnTo) ? "redirect:/admin/accounts/" + id : "redirect:/admin?tab=accounts";
    }

    @PostMapping("/jobs/{id}/approve")
    public String approveJob(@PathVariable Long id, @RequestParam(required = false) Long version, Authentication auth, RedirectAttributes ra) {
        try {
            jobService.approve(id, userService.findByEmail(auth.getName()), version);
            ra.addFlashAttribute("success", "Đã duyệt tin — tin sẽ hiển thị công khai.");
        } catch (BadRequestException | ConflictException ex) { ra.addFlashAttribute("error", "Không thể duyệt: " + ex.getMessage()); }
        return "redirect:/admin?tab=moderation";
    }

    @PostMapping("/jobs/{id}/force-close")
    public String forceCloseJob(@PathVariable Long id, @RequestParam(required = false) String reason,
                                @RequestParam(required = false) Long version,
                                @RequestParam(required = false) String returnTo,
                                Authentication auth, RedirectAttributes ra) {
        String normalized = reason == null ? "" : reason.trim();
        try {
            jobService.forceClose(id, reason, userService.findByEmail(auth.getName()), version);
            ra.addFlashAttribute("success", "Đã gỡ tin khỏi trang công khai.");
        } catch (FieldValidationException ex) {
            if ("reason".equals(ex.getField())) {
                ra.addFlashAttribute("forceCloseErrorId", id);
                ra.addFlashAttribute("forceCloseReasonError", ex.getMessage());
                ra.addFlashAttribute("forceCloseReasonValue", normalized);
            } else {
                ra.addFlashAttribute("error", ex.getMessage());
            }
        } catch (BadRequestException | ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return jobModerationRedirect(id, returnTo);
    }

    private String jobModerationRedirect(Long id, String returnTo) {
        return "detail".equals(returnTo) ? "redirect:/admin/jobs/" + id : "redirect:/admin?tab=moderation";
    }

    @PostMapping("/jobs/{id}/reject")
    public String rejectJob(@PathVariable Long id, @RequestParam(required = false) String reason,
                            @RequestParam(required = false) Long version,
                            @RequestParam(required = false) String returnTo,
                            Authentication auth, RedirectAttributes ra) {
        String normalized = reason == null ? "" : reason.trim();
        try {
            jobService.reject(id, normalized, userService.findByEmail(auth.getName()), version);
            ra.addFlashAttribute("success", "Đã gửi yêu cầu chỉnh sửa cho nhà tuyển dụng.");
        } catch (FieldValidationException ex) {
            if ("reason".equals(ex.getField())) {
                ra.addFlashAttribute("rejectReasonErrorId", id);
                ra.addFlashAttribute("rejectReasonError", ex.getMessage());
                ra.addFlashAttribute("rejectReasonValue", normalized);
            } else {
                ra.addFlashAttribute("error", ex.getMessage());
            }
        } catch (BadRequestException | ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return jobModerationRedirect(id, returnTo);
    }
}
