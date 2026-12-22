package vn.chuyennghe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.CapacityExceededException;
import vn.chuyennghe.common.exception.CapacityWarningConfirmationRequiredException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.service.ApplicationService;
import vn.chuyennghe.service.CandidateEvaluationService;
import vn.chuyennghe.service.CandidatePoolService;
import vn.chuyennghe.service.CompanyService;
import vn.chuyennghe.service.FileStorageService;
import vn.chuyennghe.service.InterviewService;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.OfferService;
import vn.chuyennghe.service.RecruitmentAnalyticsService;
import vn.chuyennghe.service.UserService;
import vn.chuyennghe.dto.request.JobRequest;
import vn.chuyennghe.dto.request.OfferRequest;
import vn.chuyennghe.dto.request.CompanyCreateRequest;
import vn.chuyennghe.dto.request.CompanyUpdateRequest;
import vn.chuyennghe.dto.request.CandidateEvaluationRequest;
import vn.chuyennghe.validation.ValidationPolicies;

/**
 * Khu vực NHÀ TUYỂN DỤNG: tổng quan, quản lý tin (đăng/sửa/xoá), hồ sơ ứng viên.
 */
@Controller
@RequestMapping("/employer")
@RequiredArgsConstructor
@Slf4j
public class EmployerController {

    private final UserService userService;
    private final JobService jobService;
    private final ApplicationService applicationService;
    private final CompanyService companyService;
    private final InterviewService interviewService;
    private final OfferService offerService;
    private final FileStorageService fileStorageService;
    private final CandidateEvaluationService candidateEvaluationService;
    private final CandidatePoolService candidatePoolService;
    private final RecruitmentAnalyticsService recruitmentAnalyticsService;
    private final Clock clock;

    private User me(Authentication auth) {
        return userService.findByEmail(auth.getName());
    }

    /** Công ty của NTD, hoặc null nếu chưa gắn công ty (điều hướng sang trang thiết lập). */
    private Long companyIdOrNull(User user) {
        return user.getCompany() == null ? null : user.getCompany().getId();
    }

    private Long parseLongOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return Long.valueOf(raw.trim()); } catch (NumberFormatException ex) { return null; }
    }

    private ApplicationStatus parseApplicationStatus(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return ApplicationStatus.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return null; }
    }

    private String redirectCandidates(String jobId) {
        Long parsed = parseLongOrNull(jobId);
        return parsed == null ? "redirect:/employer/candidates" : "redirect:/employer/candidates?jobId=" + parsed;
    }

    private String candidateNameOf(Application application) {
        String name = application != null ? application.getSnapshotName() : null;
        if (name == null || name.isBlank()) {
            User candidate = application != null ? application.getCandidate() : null;
            name = (candidate != null && candidate.getFullName() != null && !candidate.getFullName().isBlank())
                    ? candidate.getFullName() : "Ứng viên";
        }
        return name;
    }

    private String redirectToCompanySetup(RedirectAttributes ra) {
        ra.addFlashAttribute("error", "Hãy thiết lập thông tin công ty trước khi tiếp tục.");
        return "redirect:/employer/company";
    }

    /* ---------------- Tổng quan ---------------- */

    @GetMapping("/dashboard")
    public String dashboard(Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        Long cid = companyIdOrNull(me);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        userService.assertCanViewCandidates(me);
        if (me.isInterviewer()) {
            InterviewService.MyInterviews workspace = interviewService.myInterviews(me);
            java.util.List<Interview> assigned = java.util.stream.Stream.of(
                            workspace.upcoming(), workspace.pendingEvaluation(), workspace.evaluated(), workspace.history())
                    .flatMap(java.util.Collection::stream).toList();
            model.addAttribute("interviewerDashboard", true);
            model.addAttribute("workspace", workspace);
            model.addAttribute("todayInterviewCount", assigned.stream()
                    .filter(i -> i.getScheduledAt() != null
                            && i.getScheduledAt().toLocalDate().equals(LocalDate.now(clock)))
                    .filter(i -> i.getStatus() != InterviewStatus.CANCELLED
                            && i.getStatus() != InterviewStatus.DECLINED)
                    .count());
            model.addAttribute("upcomingInterviewCount", workspace.upcoming().size());
            model.addAttribute("pendingEvaluationCount", workspace.pendingEvaluation().size());
            model.addAttribute("evaluatedInterviewCount", workspace.evaluated().size());
            model.addAttribute("assignedCandidateCount", java.util.stream.Stream.of(
                            workspace.upcoming(), workspace.pendingEvaluation())
                    .flatMap(java.util.Collection::stream)
                    .map(Interview::getApplication).filter(java.util.Objects::nonNull)
                    .map(Application::getCandidate).filter(java.util.Objects::nonNull)
                    .map(User::getId).filter(java.util.Objects::nonNull).distinct().count());
            return "employer/dashboard";
        }
        model.addAttribute("interviewerDashboard", false);
        model.addAttribute("activeCount", jobService.countActiveJobsOfCompany(cid));
        model.addAttribute("pendingCount", jobService.countJobsOfCompanyByStatus(cid, JobStatus.PENDING_APPROVAL));
        model.addAttribute("totalViews", jobService.totalViewsOfCompany(cid));
        model.addAttribute("candidateCount", applicationService.countForDashboard(me));
        model.addAttribute("newCount", applicationService.countNewForDashboard(me));
        model.addAttribute("recentApplications", applicationService.recentForDashboard(me));
        model.addAttribute("focusJobs", jobService.focusJobsOfCompany(cid));
        return "employer/dashboard";
    }

    @GetMapping("/my-interviews")
    public String myInterviews(Authentication auth, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("workspace", interviewService.myInterviews(me(auth)));
            model.addAttribute("now", LocalDateTime.now(clock));
            return "employer/my-interviews";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/dashboard";
        }
    }

    /* ---------------- Quản lý tin ---------------- */

    @GetMapping("/jobs")
    public String jobs(@RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "10") int size,
                       Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        userService.assertCanManageCompany(employer);
        int safePage = Math.max(page, 0);
        int safeSize = java.util.Set.of(10, 20, 50).contains(size) ? size : 10;
        Page<Job> jobs = jobService.pageJobsOfCompany(cid, PageRequest.of(safePage, safeSize));
        if (jobs.getTotalPages() > 0 && safePage >= jobs.getTotalPages()) {
            jobs = jobService.pageJobsOfCompany(cid, PageRequest.of(jobs.getTotalPages() - 1, safeSize));
        }
        model.addAttribute("jobs", jobs);
        model.addAttribute("pageSize", safeSize);
        return "employer/jobs";
    }

    @GetMapping("/jobs/new")
    public String newJob(Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        if (companyIdOrNull(me) == null) {
            return redirectToCompanySetup(ra);
        }
        try {
            jobService.assertCanPost(me);
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/dashboard";
        }
        model.addAttribute("form", new JobRequest());
        model.addAttribute("editing", false);
        return "employer/job-form";
    }

    @GetMapping("/jobs/{id}/edit")
    public String editJob(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        jobService.assertCanPost(employer);
        Job job = jobService.findJobOfCompany(id, cid);
        if (!jobService.isEditable(job)) {
            ra.addFlashAttribute("error", "Tin ở trạng thái «" + job.getStatus().getLabel() + "» không thể chỉnh sửa.");
            return "redirect:/employer/jobs";
        }
        model.addAttribute("form", toForm(job));
        model.addAttribute("editing", true);
        model.addAttribute("job", job);
        return "employer/job-form";
    }

    @PostMapping("/jobs/save")
    public String saveJob(@Valid @ModelAttribute("form") JobRequest form,
                          BindingResult binding,
                          Authentication auth,
                          Model model,
                          RedirectAttributes ra) {
        User me = me(auth);
        Long cid = companyIdOrNull(me);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        jobService.assertCanPost(me);

        if (!form.isNegotiable() && form.getSalaryMin() != null && form.getSalaryMax() != null
                && form.getSalaryMin() > form.getSalaryMax()) {
            binding.rejectValue("salaryMax", "range", "Lương tối đa phải lớn hơn hoặc bằng lương tối thiểu.");
        }
        if (form.getDeadline() != null && form.getDeadline().isBefore(LocalDate.now(clock))) {
            binding.rejectValue("deadline", "past", "Hạn nhận hồ sơ phải từ hôm nay trở đi.");
        }
        if (binding.hasErrors()) {
            model.addAttribute("editing", form.getId() != null);
            if (form.getId() != null) {
                model.addAttribute("job", jobService.findJobOfCompany(form.getId(), cid));
            }
            return "employer/job-form";
        }
        try {
            if (form.getId() == null) {
                jobService.createFromForm(form, me);
                ra.addFlashAttribute("success", "Đã gửi tin cho quản trị viên duyệt — tin sẽ hiển thị sau khi được chấp thuận.");
            } else {
                Job job = jobService.findJobOfCompany(form.getId(), cid);
                job = jobService.updateFromForm(job, form, me, form.getVersion());
                String updateMessage = switch (job.getStatus()) {
                    case ACTIVE -> "Đã cập nhật tin — thay đổi hiển thị ngay trên trang công khai.";
                    case PENDING_APPROVAL -> "Đã cập nhật tin — tin tiếp tục chờ quản trị viên duyệt.";
                    default -> "Đã cập nhật tin.";
                };
                ra.addFlashAttribute("success", updateMessage);
            }
        } catch (IllegalArgumentException ex) {
            binding.reject("jobError", ex.getMessage());
            model.addAttribute("editing", form.getId() != null);
            if (form.getId() != null) {
                model.addAttribute("job", jobService.findJobOfCompany(form.getId(), cid));
            }
            return "employer/job-form";
        }
        return "redirect:/employer/jobs";
    }

    @PostMapping("/jobs/{id}/delete")
    public String deleteJob(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        userService.assertCanManageCompany(employer);
        boolean deleted = jobService.deleteJob(id, cid, me(auth));
        ra.addFlashAttribute("success", deleted
                ? "Đã xoá tin tuyển dụng."
                : "Tin đã có ứng viên nộp hồ sơ nên được chuyển sang trạng thái Đã đóng thay vì xoá hẳn.");
        return "redirect:/employer/jobs";
    }

    private JobRequest toForm(Job job) {
        JobRequest form = new JobRequest();
        form.setId(job.getId());
        form.setVersion(job.getVersion());
        form.setTitle(job.getTitle());
        form.setIndustry(job.getIndustry());
        form.setLocation(job.getLocation());
        form.setEmploymentType(job.getEmploymentType());
        form.setLevel(job.getLevel());
        form.setSalaryMin(job.getSalaryMin());
        form.setSalaryMax(job.getSalaryMax());
        form.setNegotiable(job.isNegotiable());
        form.setTags(job.getTags());
        form.setDescription(job.getDescription());
        form.setRequirements(job.getRequirements());
        form.setBenefits(job.getBenefits());
        form.setDeadline(job.getDeadline());
        form.setQuantity(job.getQuantity());
        return form;
    }

    /* ---------------- Hồ sơ ứng viên ---------------- */

    @GetMapping("/candidates")
    public String candidates(@RequestParam(required = false) String jobId,
                             @RequestParam(required = false) String status,
                             @RequestParam(required = false) String keyword,
                             @RequestParam(required = false) String skill,
                             @RequestParam(required = false) String education,
                             @RequestParam(required = false) Integer minExperienceYears,
                             @RequestParam(required = false) Integer maxExperienceYears,
                             @RequestParam(required = false) Boolean shortlisted,
                             @RequestParam(required = false) Boolean favorite,
                             @RequestParam(required = false) Boolean talentPool,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "10") int size,
                             Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) return redirectToCompanySetup(ra);
        userService.assertCanViewCandidates(employer);
        Long parsedJobId = parseLongOrNull(jobId);
        ApplicationStatus parsedStatus = parseApplicationStatus(status);
        int safePage = Math.max(page, 0);
        int safeSize = java.util.Set.of(10, 20, 50).contains(size) ? size : 10;
        String kw = keyword == null ? "" : keyword.trim();
        String sk = skill == null ? "" : skill.trim();
        String edu = education == null ? "" : education.trim();
        if (kw.length() > 100) throw new BadRequestException("Từ khóa không được vượt quá 100 ký tự.");
        if (sk.length() > 100) throw new BadRequestException("Kỹ năng không được vượt quá 100 ký tự.");
        if (edu.length() > 150) throw new BadRequestException("Học vấn không được vượt quá 150 ký tự.");
        if (minExperienceYears != null && (minExperienceYears < 0 || minExperienceYears > 60))
            throw new BadRequestException("Kinh nghiệm tối thiểu phải từ 0 đến 60 năm.");
        if (maxExperienceYears != null && (maxExperienceYears < 0 || maxExperienceYears > 60))
            throw new BadRequestException("Kinh nghiệm tối đa phải từ 0 đến 60 năm.");
        if (minExperienceYears != null && maxExperienceYears != null && minExperienceYears > maxExperienceYears) {
            throw new BadRequestException("Kinh nghiệm tối thiểu không được lớn hơn kinh nghiệm tối đa.");
        }
        Pageable pageable = PageRequest.of(safePage, safeSize);
        Page<Application> result = applicationService.searchCompany(employer, parsedJobId, parsedStatus, kw, sk, edu, minExperienceYears, maxExperienceYears, shortlisted, favorite, talentPool, pageable);
        if (result.getTotalPages() > 0 && safePage >= result.getTotalPages()) {
            safePage = result.getTotalPages() - 1;
            result = applicationService.searchCompany(employer, parsedJobId, parsedStatus, kw, sk, edu, minExperienceYears, maxExperienceYears, shortlisted, favorite, talentPool, PageRequest.of(safePage, safeSize));
        }
        java.util.List<Long> applicationIds = result.getContent().stream().map(Application::getId).filter(java.util.Objects::nonNull).toList();
        java.util.List<Long> candidateIds = result.getContent().stream().map(Application::getCandidate).filter(java.util.Objects::nonNull).map(User::getId).filter(java.util.Objects::nonNull).distinct().toList();
        java.util.Map<Long, Interview> latestInterviews = interviewService.latestForApplications(applicationIds, employer.isInterviewer() ? employer.getId() : null);
        java.util.Map<Long, CandidateEvaluationService.EvaluationSummary> evaluationSummaries = candidateEvaluationService.summariesForApplications(applicationIds, employer);
        java.util.Set<Long> talentPoolCandidateIds = candidatePoolService.membersForCandidates(employer, candidateIds);
        result.getContent().forEach(a -> {
            a.setInterview(latestInterviews.get(a.getId()));
            CandidateEvaluationService.EvaluationSummary summary = evaluationSummaries.get(a.getId());
            a.setEvaluationCount(summary == null ? 0 : summary.count());
            a.setEvaluationAverageScore(summary == null ? 0d : summary.averageScore());
            a.setTalentPoolMember(a.getCandidate() != null && talentPoolCandidateIds.contains(a.getCandidate().getId()));
        });
        model.addAttribute("applications", result);
        model.addAttribute("myJobs", jobService.allJobsOfCompany(cid));
        model.addAttribute("fJobId", parsedJobId); model.addAttribute("fStatus", parsedStatus);
        model.addAttribute("fKeyword", kw); model.addAttribute("fSkill", sk); model.addAttribute("fEducation", edu);
        model.addAttribute("fMinExperience", minExperienceYears); model.addAttribute("fMaxExperience", maxExperienceYears);
        model.addAttribute("fShortlisted", shortlisted); model.addAttribute("fFavorite", favorite); model.addAttribute("fTalentPool", talentPool);
        model.addAttribute("statuses", ApplicationStatus.values());
        if (jobId != null && !jobId.isBlank() && parsedJobId == null) model.addAttribute("jobFilterError", "Tin tuyển dụng đã chọn không hợp lệ. Vui lòng chọn lại.");
        if (status != null && !status.isBlank() && parsedStatus == null) model.addAttribute("statusFilterError", "Trạng thái đã chọn không hợp lệ. Vui lòng chọn lại.");
        return "employer/candidates";
    }

    @PostMapping("/applications/{id}/status")
    public String updateStatus(@PathVariable Long id,
                               @RequestParam(required = false) String status,
                               @RequestParam(required = false) String jobId,
                               @RequestParam(required = false) String reason,
                               Authentication auth,
                               RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        try {
            userService.assertCanManageCompany(employer);
            ApplicationStatus parsedStatus = parseApplicationStatus(status);
            if (parsedStatus == null) {
                ra.addFlashAttribute("statusErrorId", id);
                ra.addFlashAttribute("statusFieldError", "Trạng thái không hợp lệ. Vui lòng chọn lại.");
                return redirectCandidates(jobId);
            }
            ra.addFlashAttribute("statusValueId", id);
            ra.addFlashAttribute("statusValue", parsedStatus.name());
            if (parsedStatus == ApplicationStatus.INTERVIEW) {
                return "redirect:/employer/applications/" + id + "/interview";
            }
            if (parsedStatus == ApplicationStatus.OFFER) {
                return "redirect:/employer/applications/" + id + "/offer";
            }
            String normalizedReason = reason == null ? "" : reason.trim();
            if (normalizedReason.length() > 1000) {
                ra.addFlashAttribute("statusReasonErrorId", id);
                ra.addFlashAttribute("statusReasonFieldError", "Lý do / feedback không được vượt quá 1000 ký tự.");
                ra.addFlashAttribute("statusReasonValue", normalizedReason);
                return redirectCandidates(jobId);
            }
            if (parsedStatus == ApplicationStatus.REJECTED && normalizedReason.isBlank()) {
                ra.addFlashAttribute("statusReasonErrorId", id);
                ra.addFlashAttribute("statusReasonFieldError", "Vui lòng nhập lý do / feedback khi từ chối đơn.");
                return redirectCandidates(jobId);
            }
            applicationService.updateStatus(id, parsedStatus, employer, normalizedReason);
            ra.addFlashAttribute("success", "Đã cập nhật trạng thái: " + parsedStatus.getLabel() + ".");
        } catch (FieldValidationException ex) {
            if ("reason".equals(ex.getField())) {
                ra.addFlashAttribute("statusReasonErrorId", id);
                ra.addFlashAttribute("statusReasonFieldError", ex.getMessage());
                ra.addFlashAttribute("statusReasonValue", reason == null ? "" : reason);
            } else {
                ra.addFlashAttribute("error", ex.getMessage());
            }
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return redirectCandidates(jobId);
    }

    @PostMapping("/applications/{id}/shortlist")
    public String toggleShortlist(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try { candidatePoolService.toggleShortlist(me(auth), id); ra.addFlashAttribute("success", "Đã cập nhật danh sách shortlist."); }
        catch (IllegalArgumentException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return "redirect:/employer/candidates";
    }

    @PostMapping("/applications/{id}/favorite")
    public String toggleFavorite(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try { candidatePoolService.toggleFavorite(me(auth), id); ra.addFlashAttribute("success", "Đã cập nhật ứng viên yêu thích."); }
        catch (IllegalArgumentException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return "redirect:/employer/candidates";
    }

    @PostMapping("/applications/{id}/talent-pool")
    public String toggleTalentPool(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try { boolean inPool = candidatePoolService.toggle(me(auth), id); ra.addFlashAttribute("success", inPool ? "Đã thêm ứng viên vào Talent Pool." : "Đã bỏ ứng viên khỏi Talent Pool."); }
        catch (IllegalArgumentException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return "redirect:/employer/candidates";
    }

    @GetMapping("/applications/{id}/evaluation")
    public String evaluation(@PathVariable Long id, @RequestParam(required = false) Long roundId, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        try {
            Application app = applicationService.findByIdForCompanyView(id, employer);
            var rounds = candidateEvaluationService.roundsForEvaluation(id, employer);
            if (rounds.isEmpty()) {
                ra.addFlashAttribute("error", "Ứng viên chưa có vòng phỏng vấn phù hợp để lập scorecard.");
                return "redirect:/employer/candidates";
            }
            // Resolve vòng được chọn trong một biến cục bộ cuối cùng.
            // Không re-assign biến sau khi đã dùng trong lambda/stream để tránh
            // lỗi Java: local variable must be final or effectively final.
            final Long selectedRoundId = resolveSelectedRoundId(roundId, rounds);

            CandidateEvaluation existing = candidateEvaluationService.findMineForRound(id, selectedRoundId, employer);
            CandidateEvaluationRequest form = toEvaluationForm(existing, selectedRoundId);
            populateEvaluationModel(model, app, rounds, selectedRoundId, form, employer);
            return "employer/evaluation-form";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }
    }

    private Long resolveSelectedRoundId(Long requestedRoundId, java.util.List<Interview> rounds) {
        if (requestedRoundId != null
                && rounds.stream().anyMatch(i -> requestedRoundId.equals(i.getId()))) {
            return requestedRoundId;
        }

        // Khi mở Scorecard mà chưa chỉ rõ vòng, ưu tiên vòng COMPLETED mới nhất.
        // Nếu chưa có vòng nào COMPLETED thì dùng vòng cuối cùng/mới nhất.
        return rounds.stream()
                .filter(i -> i.getStatus() == InterviewStatus.COMPLETED)
                .reduce((first, second) -> second)
                .map(Interview::getId)
                .orElse(rounds.get(rounds.size() - 1).getId());
    }

    @PostMapping("/applications/{id}/evaluation")
    public String saveEvaluation(@PathVariable Long id, @Valid @ModelAttribute("evaluation") CandidateEvaluationRequest form, BindingResult binding, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        try {
            if (binding.hasErrors()) {
                Application app = applicationService.findByIdForCompanyView(id, employer);
                var rounds = candidateEvaluationService.roundsForEvaluation(id, employer);
                populateEvaluationModel(model, app, rounds, form.getInterviewId(), form, employer);
                return "employer/evaluation-form";
            }
            candidateEvaluationService.save(id, employer, form);
            ra.addFlashAttribute("success", "Đã lưu scorecard cho " + candidateEvaluationService.listByRound(id, form.getInterviewId(), employer).stream().findFirst().map(e -> e.getInterview().getDisplayTitle()).orElse("vòng phỏng vấn") + ".");
            return "redirect:/employer/applications/" + id + "/evaluation?roundId=" + form.getInterviewId();
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            try {
                Application app = applicationService.findByIdForCompanyView(id, employer);
                var rounds = candidateEvaluationService.roundsForEvaluation(id, employer);
                populateEvaluationModel(model, app, rounds, form.getInterviewId(), form, employer);
            } catch (Exception ignored) { }
            return "employer/evaluation-form";
        }
    }

    private CandidateEvaluationRequest toEvaluationForm(CandidateEvaluation existing, Long roundId) {
        CandidateEvaluationRequest form = new CandidateEvaluationRequest();
        form.setInterviewId(roundId);
        if (existing != null) {
            // Chỉ nạp dữ liệu của đúng scorecard thuộc đúng interview round đang chọn.
            // Không copy dữ liệu từ application/round khác.
            form.setVersion(existing.getVersion());
            form.setSkillScore(existing.getSkillScore());
            form.setExperienceScore(existing.getExperienceScore());
            form.setTechnicalScore(existing.getTechnicalScore());
            form.setInterviewScore(existing.getInterviewScore());
            form.setCultureFitScore(existing.getCultureFitScore());
            form.setRecommendation(existing.getRecommendation());
            form.setComments(existing.getComments());
        } else {
            // Vòng mới chưa có scorecard: luôn khởi tạo lại 0 cho cả 5 tiêu chí.
            // Đây là scorecard mới hoàn toàn, tuyệt đối không giữ điểm của vòng trước.
            form.setSkillScore(java.math.BigDecimal.ZERO.setScale(2));
            form.setExperienceScore(java.math.BigDecimal.ZERO.setScale(2));
            form.setTechnicalScore(java.math.BigDecimal.ZERO.setScale(2));
            form.setInterviewScore(java.math.BigDecimal.ZERO.setScale(2));
            form.setCultureFitScore(java.math.BigDecimal.ZERO.setScale(2));
            form.setRecommendation(null);
            form.setComments(null);
            form.setVersion(null);
        }
        return form;
    }

    private void populateEvaluationModel(Model model, Application app, java.util.List<Interview> rounds, Long selectedRoundId,
                                         CandidateEvaluationRequest form, User employer) {
        model.addAttribute("application", app);
        model.addAttribute("applicationId", app.getId());
        model.addAttribute("candidateName", candidateNameOf(app));
        model.addAttribute("jobTitle", app.getJob() != null ? app.getJob().getTitle() : "Tin tuyển dụng");
        model.addAttribute("evaluation", form);
        model.addAttribute("rounds", rounds);
        model.addAttribute("selectedRoundId", selectedRoundId);
        model.addAttribute("recommendations", EvaluationRecommendation.values());
        model.addAttribute("evaluations", selectedRoundId == null ? java.util.List.of() : candidateEvaluationService.listByRound(app.getId(), selectedRoundId, employer));
        model.addAttribute("averageScore", selectedRoundId == null ? 0d : candidateEvaluationService.averageOverallForRound(app.getId(), selectedRoundId, employer));
    }

    /** Đóng tin chủ động — giữ lịch sử ứng viên nhưng ngừng nhận hồ sơ. */
    @PostMapping("/jobs/{id}/close")
    public String closeJob(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) {
            return redirectToCompanySetup(ra);
        }
        userService.assertCanManageCompany(employer);
        try {
            jobService.close(id, cid, me(auth));
            ra.addFlashAttribute("success", "Đã đóng tin tuyển dụng. Muốn mở lại, hãy sửa tin và gửi duyệt.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/jobs";
    }


    @GetMapping("/applications/{id}/cv")
    public ResponseEntity<Resource> downloadApplicationCv(@PathVariable Long id,
                                                           @RequestParam(defaultValue = "false") boolean inline,
                                                           Authentication auth) {
        User employer = me(auth);
        var app = applicationService.findByIdForCompanyView(id, employer);
        Resource resource = fileStorageService.load(app.getSnapshotCvStoredPath());
        String filename = app.getSnapshotCvOriginalName() == null ? "CV-snapshot.pdf" : app.getSnapshotCvOriginalName();
        ContentDisposition disposition = inline
                ? ContentDisposition.inline().filename(filename).build()
                : ContentDisposition.attachment().filename(filename).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    @GetMapping("/applications/{id}/interview")
    public String interviewForm(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        if (companyIdOrNull(employer) == null) return redirectToCompanySetup(ra);
        try {
            var app = applicationService.findByIdForCompany(id, employer);
            Interview interview = applicationService.findInterview(id);
            boolean reschedule = app.getStatus() == ApplicationStatus.INTERVIEW
                    && interview != null && InterviewService.isReopenable(interview.getStatus());
            if (app.getStatus() != ApplicationStatus.SCREENING && !reschedule) {
                throw new vn.chuyennghe.common.exception.BadRequestException(app.getStatus() == ApplicationStatus.INTERVIEW
                        ? "Đơn này đang có lịch phỏng vấn chờ xử lý. Hãy chỉnh sửa lịch hiện có."
                        : "Đơn phải ở bước Xem hồ sơ trước khi lên lịch phỏng vấn.");
            }
            model.addAttribute("application", app);
            // Đặt lại lịch: hiển thị form trống (tạo lịch mới) thay vì form sửa lịch cũ.
            Interview formInterview = reschedule ? null : interview;
            model.addAttribute("interview", formInterview);
            addInterviewFormModel(model, app, formInterview);
            model.addAttribute("reschedule", reschedule);
            return "employer/interview-form";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }
    }

    private void addInterviewFormModel(Model model, Application application, Interview interview) {
        Job job = application == null ? null : application.getJob();
        Long applicationId = application == null ? null : application.getId();
        model.addAttribute("applicationId", applicationId);
        model.addAttribute("interviewFormAction", interview != null
                ? "/employer/interviews/" + interview.getId() + "/edit"
                : "/employer/applications/" + applicationId + "/interview");
        DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
        DateTimeFormatter displayDateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        DateTimeFormatter displayDate = DateTimeFormatter.ofPattern("dd/MM/yyyy");

        model.addAttribute("scheduledAtValue", interview != null && interview.getScheduledAt() != null
                ? interview.getScheduledAt().format(dateTimeFormatter) : "");
        model.addAttribute("originalScheduledAtValue", interview != null && interview.getScheduledAt() != null
                ? interview.getScheduledAt().format(dateTimeFormatter) : "");
        if (!model.containsAttribute("formRoundTitle")) model.addAttribute("formRoundTitle", interview != null ? interview.getDisplayTitle() : "");
        LocalDateTime scheduleMin = interview == null
                ? LocalDateTime.now(clock).plusHours(InterviewService.RESCHEDULE_MIN_NOTICE_HOURS)
                : (interview.getScheduledAt() != null ? interview.getScheduledAt() : LocalDateTime.now(clock));
        model.addAttribute("scheduledAtMinValue", scheduleMin.format(dateTimeFormatter));
        if (!model.containsAttribute("formDurationMinutes")) model.addAttribute("formDurationMinutes", interview != null ? interview.getDurationMinutes() : 60);
        model.addAttribute("jobTitle", job != null ? job.getTitle() : "Tin tuyển dụng");

        // Render candidate name as a plain String so Thymeleaf never has to traverse
        // application.candidate on a detached/lazy entity. Existing applications may
        // not have snapshotName, so fall back safely to the current candidate name.
        String candidateName = application != null ? application.getSnapshotName() : null;
        if (candidateName == null || candidateName.isBlank()) {
            User candidate = application != null ? application.getCandidate() : null;
            candidateName = (candidate != null && candidate.getFullName() != null && !candidate.getFullName().isBlank())
                    ? candidate.getFullName()
                    : "Ứng viên";
        }
        model.addAttribute("candidateName", candidateName);
        model.addAttribute("jobOpenDateText", job != null && job.getPostedAt() != null
                ? job.getPostedAt().format(displayDateTime) : "—");
        model.addAttribute("jobDeadlineText", job != null && job.getDeadline() != null
                ? job.getDeadline().format(displayDate) : "Không giới hạn");
        model.addAttribute("jobDeadlineInfo", job != null && job.getDeadline() != null
                ? "Hạn nhận hồ sơ: " + job.getDeadline().format(displayDate)
                : "Tin không đặt hạn nhận hồ sơ");

        Long companyId = job != null && job.getCompany() != null ? job.getCompany().getId() : null;
        if (companyId != null) model.addAttribute("interviewers", userService.activeInterviewers(companyId));

        if (!model.containsAttribute("fieldErrors")) {
            model.addAttribute("fieldErrors", new LinkedHashMap<String, String>());
        }
        if (!model.containsAttribute("formScheduledAt")) {
            model.addAttribute("formScheduledAt", model.getAttribute("scheduledAtValue"));
        }
        if (!model.containsAttribute("formLocationType")) {
            model.addAttribute("formLocationType", interview != null && interview.getMeetingUrl() != null && !interview.getMeetingUrl().isBlank() ? "ONLINE" : "OFFICE");
        }
        if (!model.containsAttribute("formOfficeAddress")) {
            model.addAttribute("formOfficeAddress", interview != null && interview.getLocation() != null ? interview.getLocation() : "");
        }
        if (!model.containsAttribute("formMeetingType")) {
            model.addAttribute("formMeetingType", inferMeetingType(interview != null ? interview.getMeetingUrl() : null));
        }
        if (!model.containsAttribute("formMeetingUrl")) {
            model.addAttribute("formMeetingUrl", interview != null && interview.getMeetingUrl() != null ? interview.getMeetingUrl() : "");
        }
        if (!model.containsAttribute("formInterviewerUserId")) {
            model.addAttribute("formInterviewerUserId", interview != null && interview.getInterviewerUser() != null ? interview.getInterviewerUser().getId() : null);
        }
        if (!model.containsAttribute("formNote")) {
            model.addAttribute("formNote", interview != null && interview.getNote() != null ? interview.getNote() : "");
        }
        if (!model.containsAttribute("formStatus")) {
            model.addAttribute("formStatus", interview != null && interview.getStatus() != null ? interview.getStatus().name() : "");
        }
        if (!model.containsAttribute("formResult")) {
            model.addAttribute("formResult", interview != null && interview.getResult() != null ? interview.getResult() : "");
        }
    }

    private java.util.List<InterviewStatus> interviewStatusesForEmployer(InterviewStatus current) {
        java.util.List<InterviewStatus> statuses = new java.util.ArrayList<>();
        statuses.add(InterviewStatus.SCHEDULED);
        statuses.add(InterviewStatus.CANCELLED);
        statuses.add(InterviewStatus.NO_SHOW);
        if (current == InterviewStatus.CONFIRMED || current == InterviewStatus.DECLINED) {
            statuses.add(0, current);
        }
        return statuses.stream().distinct().toList();
    }

    @PostMapping("/applications/{id}/interview")
    public String saveInterview(@PathVariable Long id,
                                 @RequestParam(required = false) String scheduledAt,
                                 @RequestParam(required = false) String durationMinutes,
                                 @RequestParam(required = false) String roundTitle,
                                 @RequestParam(required = false) String locationType,
                                 @RequestParam(required = false) String officeAddress,
                                 @RequestParam(required = false) String meetingType,
                                 @RequestParam(required = false) String meetingUrl,
                                 @RequestParam(required = false) String interviewerUserId,
                                 @RequestParam(required = false) String note,
                                 Authentication auth, Model model, RedirectAttributes ra) {
        log.warn("ENTER saveInterview: id={}, scheduledAt={}, durationMinutes={}, interviewerUserId={}, locationType={}, meetingType={}",
                id, scheduledAt, durationMinutes, interviewerUserId, locationType, meetingType);
        User employer = me(auth);
        LocalDateTime parsedScheduledAt = parseInterviewDate(scheduledAt);
        Integer parsedDurationMinutes = parseInterviewDuration(durationMinutes);
        Long parsedInterviewerUserId = parseInterviewUserId(interviewerUserId);
        Map<String, String> fieldErrors = validateInterviewInput(scheduledAt, parsedScheduledAt,
                durationMinutes, parsedDurationMinutes, roundTitle, locationType, officeAddress, meetingType, meetingUrl,
                interviewerUserId, parsedInterviewerUserId, note, false, null, null);

        if (!fieldErrors.isEmpty()) {
            try {
                var app = applicationService.findByIdForCompanyView(id, employer);
                model.addAttribute("application", app);
                model.addAttribute("interview", null);
                addInterviewFormModel(model, app, null);
                model.addAttribute("formRoundTitle", roundTitle == null ? "" : roundTitle);
                addInterviewSubmittedValues(model, scheduledAt, parsedDurationMinutes, locationType, officeAddress,
                        meetingType, meetingUrl, parsedInterviewerUserId, note, null, null);
                model.addAttribute("fieldErrors", fieldErrors);
                model.addAttribute("error", "Vui lòng kiểm tra các trường được đánh dấu.");
                return "employer/interview-form";
            } catch (IllegalArgumentException ex) {
                ra.addFlashAttribute("error", ex.getMessage());
                return "redirect:/employer/candidates";
            }
        }

        try {
            interviewService.schedule(id, employer, parsedScheduledAt, parsedDurationMinutes, roundTitle,
                    normalizeOfficeAddress(locationType, officeAddress), meetingUrl, parsedInterviewerUserId, note);
            ra.addFlashAttribute("success", "Đã lên lịch phỏng vấn và chuyển đơn sang bước Phỏng vấn.");
        } catch (IllegalArgumentException ex) {
            Map<String, String> serviceErrors = ex instanceof FieldValidationException fieldError
                    ? Map.of(fieldError.getField(), fieldError.getMessage()) : Map.of();
            try {
                var app = applicationService.findByIdForCompany(id, employer);
                model.addAttribute("application", app);
                model.addAttribute("interview", null);
                addInterviewFormModel(model, app, null);
                model.addAttribute("formRoundTitle", roundTitle == null ? "" : roundTitle);
                addInterviewSubmittedValues(model, scheduledAt, parsedDurationMinutes, locationType, officeAddress,
                        meetingType, meetingUrl, parsedInterviewerUserId, note, null, null);
                if (serviceErrors.isEmpty()) {
                    ra.addFlashAttribute("error", ex.getMessage());
                    return "redirect:/employer/applications/" + id + "/interview";
                }
                model.addAttribute("fieldErrors", serviceErrors);
                model.addAttribute("error", "Vui lòng kiểm tra các trường được đánh dấu.");
                return "employer/interview-form";
            } catch (IllegalArgumentException reloadEx) {
                ra.addFlashAttribute("error", reloadEx.getMessage());
                return "redirect:/employer/candidates";
            }
        }
        return "redirect:/employer/candidates";
    }

    @GetMapping("/applications/{id}/interviews")
    public String interviewHistory(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        try {
            Application app = applicationService.findByIdForCompanyView(id, employer);
            model.addAttribute("application", app);
            model.addAttribute("applicationId", app.getId());
            model.addAttribute("applicationStatus", app.getStatus());
            model.addAttribute("candidateName", candidateNameOf(app));
            model.addAttribute("jobId", app.getJob() != null ? app.getJob().getId() : null);
            model.addAttribute("jobTitle", app.getJob() != null ? app.getJob().getTitle() : "Tin tuyển dụng");
            model.addAttribute("interviews", interviewService.historyFor(app, employer));
            model.addAttribute("now", LocalDateTime.now(clock));
            return "employer/interviews";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }
    }

    @GetMapping("/interviews/{id}/edit")
    public String editInterview(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) return redirectToCompanySetup(ra);
        try {
            Interview interview = interviewService.findForEmployer(id, employer);
            model.addAttribute("interview", interview);
            Application application = interview.getApplication();
            model.addAttribute("application", application);
            addInterviewFormModel(model, application, interview);
            model.addAttribute("statuses", interviewStatusesForEmployer(interview.getStatus()));
            return "employer/interview-form";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }
    }

    @PostMapping("/interviews/{id}/edit")
    public String updateInterview(@PathVariable Long id,
                                  @RequestParam(required = false) String scheduledAt,
                                  @RequestParam(required = false) String durationMinutes,
                                  @RequestParam(required = false) String roundTitle,
                                  @RequestParam(required = false) String locationType,
                                  @RequestParam(required = false) String officeAddress,
                                  @RequestParam(required = false) String meetingType,
                                  @RequestParam(required = false) String meetingUrl,
                                  @RequestParam(required = false) String interviewerUserId,
                                  @RequestParam(required = false) String note,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) String result,
                                  @RequestParam(required = false) Long version,
                                  Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) return redirectToCompanySetup(ra);

        Interview interview;
        Application application;
        try {
            interview = interviewService.findForEmployer(id, employer);
            application = interview.getApplication();
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }

        LocalDateTime parsedScheduledAt = parseInterviewDate(scheduledAt);
        Integer parsedDurationMinutes = parseInterviewDuration(durationMinutes);
        Long parsedInterviewerUserId = parseInterviewUserId(interviewerUserId);
        Map<String, String> fieldErrors = validateInterviewInput(scheduledAt, parsedScheduledAt,
                durationMinutes, parsedDurationMinutes, roundTitle, locationType, officeAddress, meetingType, meetingUrl,
                interviewerUserId, parsedInterviewerUserId, note, true, status, result);

        InterviewStatus parsedStatus = parseInterviewStatus(status, fieldErrors);

        if (!fieldErrors.isEmpty()) {
            model.addAttribute("interview", interview);
            model.addAttribute("application", application);
            addInterviewFormModel(model, application, interview);
            model.addAttribute("statuses", interviewStatusesForEmployer(interview.getStatus()));
            addInterviewSubmittedValues(model, scheduledAt, parsedDurationMinutes, locationType, officeAddress,
                    meetingType, meetingUrl, parsedInterviewerUserId, note, status, result);
            model.addAttribute("fieldErrors", fieldErrors);
            model.addAttribute("error", "Vui lòng kiểm tra các trường được đánh dấu.");
            return "employer/interview-form";
        }

        try {
            interviewService.update(id, employer, parsedScheduledAt, parsedDurationMinutes, roundTitle,
                    normalizeOfficeAddress(locationType, officeAddress), meetingUrl, parsedInterviewerUserId,
                    note, parsedStatus, result, version);
            ra.addFlashAttribute("success", "Đã cập nhật lịch phỏng vấn và kết quả.");
        } catch (IllegalArgumentException ex) {
            Map<String, String> serviceErrors = ex instanceof FieldValidationException fieldError
                    ? Map.of(fieldError.getField(), fieldError.getMessage()) : Map.of();
            if (serviceErrors.isEmpty()) {
                ra.addFlashAttribute("error", ex.getMessage());
                return "redirect:/employer/interviews/" + id + "/edit";
            }
            addInterviewServiceErrorModel(model, application, interview, scheduledAt, parsedDurationMinutes,
                    locationType, officeAddress, meetingType, meetingUrl, parsedInterviewerUserId, note,
                    status, result, serviceErrors);
            model.addAttribute("error", "Vui lòng kiểm tra các trường được đánh dấu.");
            return "employer/interview-form";
        }
        return "redirect:/employer/candidates";
    }

    private LocalDateTime parseInterviewDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private Integer parseInterviewDuration(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Long parseInterviewUserId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private InterviewStatus parseInterviewStatus(String raw, Map<String, String> fieldErrors) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return InterviewStatus.valueOf(raw.trim());
        } catch (IllegalArgumentException ex) {
            fieldErrors.put("status", "Trạng thái phỏng vấn không hợp lệ.");
            return null;
        }
    }

    private Map<String, String> validateInterviewInput(String scheduledAtRaw, LocalDateTime scheduledAt,
                                                        String durationMinutesRaw, Integer durationMinutes,
                                                        String roundTitle,
                                                        String locationType, String officeAddress,
                                                        String meetingType, String meetingUrl,
                                                        String interviewerUserIdRaw, Long interviewerUserId,
                                                        String note, boolean update,
                                                        String status, String result) {
        Map<String, String> errors = new LinkedHashMap<>();

        if (roundTitle != null && roundTitle.trim().length() > 120) {
            errors.put("roundTitle", "Tên vòng phỏng vấn không được vượt quá 120 ký tự.");
        }

        if (durationMinutesRaw == null || durationMinutesRaw.isBlank()) {
            errors.put("durationMinutes", "Vui lòng chọn thời lượng phỏng vấn.");
        } else if (durationMinutes == null) {
            errors.put("durationMinutes", "Thời lượng phỏng vấn không đúng định dạng.");
        } else if (durationMinutes < 30 || durationMinutes > 120) {
            errors.put("durationMinutes", "Thời lượng phỏng vấn phải từ 30 đến 120 phút.");
        }

        if (scheduledAtRaw == null || scheduledAtRaw.isBlank()) {
            errors.put("scheduledAt", "Vui lòng chọn thời gian phỏng vấn.");
        } else if (scheduledAt == null) {
            errors.put("scheduledAt", "Ngày/giờ không đúng định dạng. Vui lòng chọn lại thời gian phỏng vấn.");
        } else if (!update && scheduledAt.isBefore(LocalDateTime.now(clock))) {
            errors.put("scheduledAt", "Thời gian phỏng vấn phải ở tương lai.");
        }

        if (interviewerUserIdRaw == null || interviewerUserIdRaw.isBlank()) {
            errors.put("interviewerUserId", "Vui lòng chọn người phỏng vấn.");
        } else if (interviewerUserId == null || interviewerUserId <= 0) {
            errors.put("interviewerUserId", "Người phỏng vấn không hợp lệ. Vui lòng chọn lại.");
        }

        String type = locationType == null ? "" : locationType.trim().toUpperCase(java.util.Locale.ROOT);
        String mt = meetingType == null ? "" : meetingType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!"OFFICE".equals(type) && !"ONLINE".equals(type)) {
            errors.put("locationType", "Vui lòng chọn hình thức phỏng vấn.");
        }

        if ("OFFICE".equals(type)) {
            String office = officeAddress == null ? "" : officeAddress.trim();
            if (office.isBlank()) {
                errors.put("officeAddress", "Vui lòng nhập địa chỉ văn phòng.");
            } else if (office.length() > 250) {
                errors.put("officeAddress", "Địa chỉ văn phòng không được vượt quá 250 ký tự.");
            }
        } else if ("ONLINE".equals(type)) {
            if (!"ZOOM".equals(mt) && !"GOOGLE_MEET".equals(mt)) {
                errors.put("meetingType", "Vui lòng chọn Zoom hoặc Google Meet.");
            }
            String url = meetingUrl == null ? "" : meetingUrl.trim();
            if (url.isBlank()) {
                errors.put("meetingUrl", "Vui lòng nhập link họp trực tuyến.");
            } else if (url.length() > 500) {
                errors.put("meetingUrl", "Link họp không được vượt quá 500 ký tự.");
            } else if (!ValidationPolicies.isValidMeetingUrl(url, mt)) {
                errors.put("meetingUrl", "Link không đúng định dạng " + ("ZOOM".equals(mt) ? "Zoom" : "Google Meet") + ".");
            }
        }

        if (note != null && note.length() > 2000) {
            errors.put("note", "Ghi chú không được vượt quá 2000 ký tự.");
        }

        if (update) {
            if (status != null && !status.isBlank()) {
                try {
                    InterviewStatus target = InterviewStatus.valueOf(status.trim());
                    if ((target == InterviewStatus.COMPLETED || target == InterviewStatus.CANCELLED || target == InterviewStatus.NO_SHOW)
                            && (result == null || result.isBlank())) {
                        errors.put("result", "Vui lòng nhập kết quả hoặc lý do khi kết thúc lịch phỏng vấn.");
                    }
                } catch (IllegalArgumentException ignored) {
                    // parseInterviewStatus() adds the field-specific error.
                }
            }
            if (result != null && result.length() > 1000) {
                errors.put("result", "Kết quả / lý do phỏng vấn không được vượt quá 1000 ký tự.");
            }
        }

        return errors;
    }

    private String normalizeOfficeAddress(String locationType, String officeAddress) {
        return "OFFICE".equalsIgnoreCase(locationType == null ? "" : locationType.trim())
                ? (officeAddress == null ? null : officeAddress.trim()) : null;
    }

    private String inferMeetingType(String url) {
        if (url == null || url.isBlank()) return "GOOGLE_MEET";
        try {
            String host = URI.create(url).getHost();
            if (host != null && host.toLowerCase(java.util.Locale.ROOT).endsWith("zoom.us")) return "ZOOM";
        } catch (IllegalArgumentException ignored) { }
        return "GOOGLE_MEET";
    }

    private void addInterviewSubmittedValues(Model model, String scheduledAt, Integer durationMinutes, String locationType, String officeAddress,
                                             String meetingType, String meetingUrl, Long interviewerUserId, String note,
                                             String status, String result) {
        model.addAttribute("formScheduledAt", scheduledAt == null ? "" : scheduledAt);
        model.addAttribute("formDurationMinutes", durationMinutes);
        model.addAttribute("formLocationType", locationType == null ? "" : locationType);
        model.addAttribute("formOfficeAddress", officeAddress == null ? "" : officeAddress);
        model.addAttribute("formMeetingType", meetingType == null ? "" : meetingType);
        model.addAttribute("formMeetingUrl", meetingUrl == null ? "" : meetingUrl);
        model.addAttribute("formInterviewerUserId", interviewerUserId);
        model.addAttribute("formNote", note == null ? "" : note);
        model.addAttribute("formStatus", status == null ? "" : status);
        model.addAttribute("formResult", result == null ? "" : result);
    }

    private void addInterviewServiceErrorModel(Model model, Application application, Interview interview,
                                               String scheduledAt, Integer durationMinutes, String locationType, String officeAddress,
                                               String meetingType, String meetingUrl, Long interviewerUserId, String note,
                                               String status, String result, Map<String, String> fieldErrors) {
        model.addAttribute("interview", interview);
        model.addAttribute("application", application);
        addInterviewFormModel(model, application, interview);
        model.addAttribute("statuses", interviewStatusesForEmployer(interview.getStatus()));
        addInterviewSubmittedValues(model, scheduledAt, durationMinutes, locationType, officeAddress, meetingType, meetingUrl, interviewerUserId, note, status, result);
        model.addAttribute("fieldErrors", fieldErrors);
    }

    /* ---------------- Yêu cầu đổi lịch của ứng viên ---------------- */

    @PostMapping("/interviews/{id}/reschedule/accept")
    public String acceptReschedule(@PathVariable Long id,
                                   @RequestParam(required = false) Long version,
                                   Authentication auth, RedirectAttributes ra) {
        User employer = me(auth);
        if (companyIdOrNull(employer) == null) return redirectToCompanySetup(ra);
        try {
            interviewService.acceptRescheduleRequest(id, employer, version);
            ra.addFlashAttribute("success", "Đã đồng ý đổi lịch. Ứng viên sẽ nhận thông báo để xác nhận lại.");
        } catch (IllegalArgumentException | vn.chuyennghe.common.exception.ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/candidates";
    }

    @PostMapping("/interviews/{id}/reschedule/reject")
    public String rejectReschedule(@PathVariable Long id,
                                   @RequestParam(required = false) String reason,
                                   @RequestParam(required = false) Long version,
                                   Authentication auth, RedirectAttributes ra) {
        User employer = me(auth);
        if (companyIdOrNull(employer) == null) return redirectToCompanySetup(ra);
        try {
            interviewService.rejectRescheduleRequest(id, employer, reason, version);
            ra.addFlashAttribute("success", "Đã giữ nguyên lịch phỏng vấn và báo cho ứng viên.");
        } catch (IllegalArgumentException | vn.chuyennghe.common.exception.ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/interviews/" + id + "/edit";
    }

    @PostMapping("/interviews/{id}/no-show")
    public String markNoShow(@PathVariable Long id,
                             @RequestParam(required = false) String reason,
                             @RequestParam(required = false) Long version,
                             Authentication auth, RedirectAttributes ra) {
        try {
            interviewService.markNoShow(id, me(auth), reason, version);
            ra.addFlashAttribute("success", "Đã ghi nhận ứng viên không tham dự phỏng vấn.");
        } catch (IllegalArgumentException | vn.chuyennghe.common.exception.ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/my-interviews";
    }

    @PostMapping("/interviews/{id}/complete")
    public String markCompleted(@PathVariable Long id,
                                @RequestParam(required = false) String result,
                                @RequestParam(required = false) Long version,
                                Authentication auth, RedirectAttributes ra) {
        try {
            Interview completed = interviewService.markCompleted(id, me(auth), result, version);
            ra.addFlashAttribute("success", "Đã xác nhận hoàn thành phỏng vấn.");
            return "redirect:/employer/applications/" + completed.getApplication().getId() + "/interviews";
        } catch (IllegalArgumentException | vn.chuyennghe.common.exception.ConflictException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/my-interviews";
    }

    /* ---------------- Đề nghị làm việc (Offer) ---------------- */

    private void addOfferContext(Model model, Application app) {
        model.addAttribute("application", app);
        model.addAttribute("applicationId", app.getId());
        model.addAttribute("candidateName", candidateNameOf(app));
        model.addAttribute("jobTitle", app.getJob() != null ? app.getJob().getTitle() : "Tin tuyển dụng");
        model.addAttribute("offerStartDateMin", LocalDate.now(clock).plusDays(1).toString());
        if (app.getJob() != null && app.getJob().getId() != null) {
            model.addAttribute("offerCapacity", offerService.getCapacityInfo(app.getId()));
        }
    }

    @GetMapping("/applications/{id}/offer")
    public String offerForm(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        if (companyIdOrNull(employer) == null) return redirectToCompanySetup(ra);
        try {
            Application app = applicationService.findByIdForCompany(id, employer);
            if (app.getStatus() != ApplicationStatus.INTERVIEW) {
                throw new BadRequestException("Chỉ có thể gửi offer khi đơn đang ở bước Phỏng vấn.");
            }
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
            OfferRequest form = new OfferRequest();
            form.setStartDate(LocalDate.now(clock).plusDays(14).toString());
            form.setExpiresAt(LocalDateTime.now(clock).plusDays(7).withSecond(0).withNano(0).format(dt));
            addOfferContext(model, app);
            model.addAttribute("form", form);
            return "employer/offer-form";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }
    }

    @PostMapping("/applications/{id}/offer")
    public String saveOffer(@PathVariable Long id,
                            @Valid @ModelAttribute("form") OfferRequest form,
                            BindingResult binding,
                            Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) return redirectToCompanySetup(ra);

        Application app;
        try {
            app = applicationService.findByIdForCompany(id, employer);
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/candidates";
        }

        Integer salary = null;
        LocalDate startDate = null;
        LocalDateTime expiresAt = null;
        if (!binding.hasFieldErrors("salary")) {
            try {
                salary = Integer.valueOf(form.getSalary().trim());
                if (salary < 1 || salary > 10000) binding.rejectValue("salary", "range", "Mức lương phải từ 1 đến 10.000 triệu/tháng.");
            } catch (NumberFormatException ex) {
                binding.rejectValue("salary", "format", "Mức lương không hợp lệ.");
            }
        }
        if (!binding.hasFieldErrors("startDate")) {
            try {
                startDate = LocalDate.parse(form.getStartDate().trim());
            } catch (DateTimeParseException ex) {
                binding.rejectValue("startDate", "format", "Ngày bắt đầu không hợp lệ.");
            }
        }
        if (!binding.hasFieldErrors("expiresAt")) {
            try {
                expiresAt = LocalDateTime.parse(form.getExpiresAt().trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
            } catch (DateTimeParseException ex) {
                binding.rejectValue("expiresAt", "format", "Thời hạn offer không hợp lệ.");
            }
        }

        if (!binding.hasErrors()) {
            try {
                offerService.createAndAdvance(id, cid, salary, startDate, expiresAt,
                        form.getBenefits(), form.getContractType(), form.getNote(), employer,
                        form.isConfirmCapacityWarning());
                ra.addFlashAttribute("success", "Đã gửi đề nghị làm việc và chuyển đơn sang bước Offer.");
                return app.getJob() != null ? "redirect:/employer/candidates?jobId=" + app.getJob().getId()
                        : "redirect:/employer/candidates";
            } catch (CapacityExceededException ex) {
                ra.addFlashAttribute("error", ex.getMessage());
                Long jobId = app.getJob() != null ? app.getJob().getId() : null;
                return jobId != null ? "redirect:/employer/candidates?jobId=" + jobId
                        : "redirect:/employer/candidates";
            } catch (CapacityWarningConfirmationRequiredException ex) {
                binding.reject("capacityWarning", ex.getMessage());
            } catch (FieldValidationException ex) {
                binding.rejectValue(ex.getField(), "offerError", ex.getMessage());
            } catch (IllegalArgumentException ex) {
                binding.reject("offerError", ex.getMessage());
            }
        }
        addOfferContext(model, app);
        return "employer/offer-form";
    }

    /* ---------------- Phân tích tuyển dụng ---------------- */

    @GetMapping("/analytics")
    public String analytics(Authentication auth, Model model, RedirectAttributes ra) {
        User employer = me(auth);
        Long cid = companyIdOrNull(employer);
        if (cid == null) return redirectToCompanySetup(ra);
        try {
            userService.assertCanViewAnalytics(employer);
            model.addAttribute("analytics", recruitmentAnalyticsService.build(cid));
            model.addAttribute("analyticsStatuses", ApplicationStatus.values());
            return "employer/analytics";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/employer/dashboard";
        }
    }

    /* ---------------- Công ty & thành viên ---------------- */

    private CompanyUpdateRequest toUpdateForm(Company c) {
        CompanyUpdateRequest f = new CompanyUpdateRequest();
        if (c == null) return f;
        f.setSector(c.getSector()); f.setSizeLabel(c.getSizeLabel()); f.setLocation(c.getLocation());
        f.setFoundedYear(c.getFoundedYear()); f.setAbout(c.getAbout()); f.setValuesText(c.getValuesText());
        f.setGallery1(c.getGallery1()); f.setGallery2(c.getGallery2());
        f.setExpectedVersion(c.getVersion());
        return f;
    }

    /** Dữ liệu chung cho trang "Công ty của tôi". Không ném lỗi để NTD chưa được xác minh vẫn xem được trạng thái. */
    private void addCompanyPageModel(Model model, User me) {
        boolean ownerCanApprove;
        try {
            userService.assertOwner(me);
            ownerCanApprove = true;
        } catch (IllegalArgumentException ex) {
            ownerCanApprove = false;
        }
        model.addAttribute("ownerCanApprove", ownerCanApprove);
        model.addAttribute("pendingMembers", ownerCanApprove ? userService.pendingMembers(me) : java.util.List.of());
        boolean canViewMembers;
        try { userService.assertCanViewCandidates(me); canViewMembers = me.getCompany() != null; }
        catch (IllegalArgumentException ex) { canViewMembers = false; }
        model.addAttribute("activeMembers", canViewMembers ? userService.activeMembers(me) : java.util.List.of());
        model.addAttribute("transferCandidates", ownerCanApprove ? userService.activeRecruitmentOwners(me) : java.util.List.of());
        model.addAttribute("companyRoles", java.util.List.of(CompanyMemberRole.RECRUITER, CompanyMemberRole.INTERVIEWER));
        model.addAttribute("companies", me.getCompany() == null
                ? companyService.allForEmployer().stream().filter(c -> c.getOwner() != null).toList()
                : java.util.List.of());
    }

    @GetMapping("/company")
    public String company(Authentication auth, Model model) {
        User me = me(auth);
        addCompanyPageModel(model, me);
        if (!model.containsAttribute("createForm")) model.addAttribute("createForm", new CompanyCreateRequest());
        if (!model.containsAttribute("updateForm")) model.addAttribute("updateForm", toUpdateForm(me.getCompany()));
        return "employer/company";
    }

    @PostMapping("/company/create")
    public String createCompany(@Valid @ModelAttribute("createForm") CompanyCreateRequest form,
                                BindingResult binding,
                                Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        if (me.getCompany() != null) {
            ra.addFlashAttribute("error", "Tài khoản đã gắn với một công ty.");
            return "redirect:/employer/company";
        }
        if (!binding.hasErrors()) {
            try {
                userService.createCompanyFor(me, form.getName(), form.getSector(), form.getSizeLabel(),
                        form.getLocation(), form.getFoundedYear(), form.getAbout());
                ra.addFlashAttribute("success", "Đã tạo công ty. Hãy chờ quản trị viên xác minh để bắt đầu đăng tin.");
                return "redirect:/employer/company";
            } catch (FieldValidationException ex) {
                binding.rejectValue(ex.getField(), "company", ex.getMessage());
            } catch (IllegalArgumentException ex) {
                binding.reject("company", ex.getMessage());
            }
        }
        addCompanyPageModel(model, me);
        model.addAttribute("updateForm", new CompanyUpdateRequest());
        return "employer/company";
    }

    @PostMapping("/company/join")
    public String joinCompany(@RequestParam(required = false) String companyId, Authentication auth, RedirectAttributes ra) {
        User me = me(auth);
        Long parsed = parseLongOrNull(companyId);
        if (parsed == null) {
            ra.addFlashAttribute("companyJoinError", "Vui lòng chọn công ty muốn tham gia.");
            return "redirect:/employer/company";
        }
        try {
            userService.attachCompany(me, parsed);
            ra.addFlashAttribute("success", "Đã gửi yêu cầu tham gia. Chủ công ty sẽ nhận thông báo để phê duyệt.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("companyJoinError", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

    @PostMapping("/company/update")
    public String updateCompany(@Valid @ModelAttribute("updateForm") CompanyUpdateRequest form,
                                BindingResult binding,
                                Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        if (!binding.hasErrors()) {
            try {
                companyService.updateForEmployer(me, form.getSector(), form.getSizeLabel(), form.getLocation(),
                        form.getFoundedYear(), form.getAbout(), form.getValuesText(), form.getGallery1(), form.getGallery2(),
                        form.getExpectedVersion());
                ra.addFlashAttribute("success", "Đã cập nhật hồ sơ công ty.");
                return "redirect:/employer/company";
            } catch (FieldValidationException ex) {
                binding.rejectValue(ex.getField(), "company", ex.getMessage());
            } catch (IllegalArgumentException ex) {
                ra.addFlashAttribute("error", ex.getMessage());
                return "redirect:/employer/company";
            }
        }
        addCompanyPageModel(model, me);
        model.addAttribute("createForm", new CompanyCreateRequest());
        return "employer/company";
    }

    @PostMapping("/company/members/{id}/approve")
    public String approveMember(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            userService.approveCompanyMember(me(auth), id);
            ra.addFlashAttribute("success", "Đã phê duyệt thành viên.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

    @PostMapping("/company/members/{id}/reject")
    public String rejectMember(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            userService.rejectCompanyMember(me(auth), id);
            ra.addFlashAttribute("success", "Đã từ chối yêu cầu tham gia.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

    @PostMapping("/company/members/{id}/role")
    public String changeMemberRole(@PathVariable Long id, @RequestParam String role, Authentication auth, RedirectAttributes ra) {
        try {
            CompanyMemberRole parsed = CompanyMemberRole.valueOf(role.trim().toUpperCase(java.util.Locale.ROOT));
            userService.changeCompanyMemberRole(me(auth), id, parsed);
            ra.addFlashAttribute("success", "Đã cập nhật quyền thành viên.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

    @PostMapping("/company/transfer-ownership")
    public String transferOwnership(@RequestParam(required = false) Long memberId,
                                    Authentication auth, RedirectAttributes ra) {
        try {
            userService.transferCompanyOwnership(me(auth), memberId);
            ra.addFlashAttribute("success", "Đã chuyển quyền chủ công ty. Bạn tiếp tục là Recruiter.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

    @PostMapping("/company/members/{id}/remove")
    public String removeMember(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            userService.removeCompanyMember(me(auth), id);
            ra.addFlashAttribute("success", "Đã xoá thành viên khỏi công ty.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/employer/company";
    }

}
