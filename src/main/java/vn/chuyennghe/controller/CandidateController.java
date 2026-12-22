package vn.chuyennghe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.common.exception.ProfileIncompleteException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.service.*;
import vn.chuyennghe.dto.request.ProfileRequest;

/**
 * Khu vực ỨNG VIÊN: tổng quan, hồ sơ/CV, đơn ứng tuyển, ứng tuyển & lưu tin.
 */
@Controller
@RequestMapping("/candidate")
@RequiredArgsConstructor
public class CandidateController {

    private final UserService userService;
    private final JobService jobService;
    private final ApplicationService applicationService;
    private final CandidateProfileService profileService;
    private final SavedJobService savedJobService;
    private final FileStorageService fileStorageService;
    private final OfferService offerService;
    private final InterviewService interviewService;
    private final Clock clock;

    private User me(Authentication auth) {
        return userService.findByEmail(auth.getName());
    }

    /* ---------------- Onboarding hồ sơ ---------------- */

    @GetMapping("/onboarding")
    public String onboarding(Authentication auth, Model model) {
        User me = me(auth);
        CandidateProfile profile = profileService.getOrCreate(me);
        model.addAttribute("profile", profile);
        if (!model.containsAttribute("form")) model.addAttribute("form", toForm(profile));
        model.addAttribute("missingFields", profileService.missingRequiredFields(me));
        return "candidate/onboarding";
    }

    @PostMapping("/onboarding/skip")
    public String skipOnboarding(Authentication auth, RedirectAttributes ra) {
        profileService.skipOnboarding(me(auth));
        ra.addFlashAttribute("success", "Bạn có thể hoàn thiện hồ sơ bất cứ lúc nào trong mục Hồ sơ & CV.");
        return "redirect:/candidate/dashboard";
    }

    /* ---------------- Tổng quan ---------------- */

    @GetMapping("/dashboard")
    public String dashboard(Authentication auth, Model model) {
        User me = me(auth);
        CandidateProfile profile = profileService.getOrCreate(me);
        model.addAttribute("profile", profile);
        var recentApplications = applicationService.latestOfCandidate(me);
        decorateApplications(recentApplications);
        model.addAttribute("recentApplications", recentApplications);
        model.addAttribute("suggestions", jobService.featuredJobs());
        model.addAttribute("totalApplications", applicationService.countOfCandidate(me));
        model.addAttribute("interviewCount", applicationService.countOfCandidateByStatus(me, ApplicationStatus.INTERVIEW));
        model.addAttribute("offerCount", applicationService.countOfCandidateByStatus(me, ApplicationStatus.OFFER));
        model.addAttribute("savedCount", savedJobService.countOf(me));
        var savedJobs = savedJobService.listOf(me);
        savedJobs.forEach(s -> {
            s.setJobPubliclyAvailable(jobService.isPubliclyAvailable(s.getJob()));
            s.setJobAvailabilityLabel(jobService.publicAvailabilityLabel(s.getJob()));
        });
        model.addAttribute("savedJobs", savedJobs);
        return "candidate/dashboard";
    }

    /* ---------------- Hồ sơ & CV ---------------- */

    @GetMapping("/profile")
    public String profilePage(Authentication auth, Model model) {
        User me = me(auth);
        CandidateProfile profile = profileService.getOrCreate(me);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", toForm(profile));
        }
        model.addAttribute("profile", profile);
        return "candidate/profile";
    }

    @PostMapping("/profile")
    public String saveProfile(@Valid @ModelAttribute("form") ProfileRequest form,
                              BindingResult binding,
                              Authentication auth,
                              Model model,
                              RedirectAttributes ra) {
        User me = me(auth);
        if (binding.hasErrors()) {
            model.addAttribute("profile", profileService.getOrCreate(me));
            return "candidate/profile";
        }
        CandidateProfile profile = profileService.updateFromForm(me, form);
        model.addAttribute("profile", profile);
        ra.addFlashAttribute("success", "Đã cập nhật hồ sơ ứng viên.");
        return "redirect:/candidate/profile";
    }


    @PostMapping("/profile/cv")
    public String uploadCv(@RequestParam(required = false) MultipartFile cv, Authentication auth, RedirectAttributes ra) {
        try {
            profileService.uploadCv(me(auth), cv);
            ra.addFlashAttribute("success", "Đã tải CV PDF lên hệ thống.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/candidate/profile";
    }

    @GetMapping("/profile/cv/download")
    public ResponseEntity<Resource> downloadCv(Authentication auth) {
        User user = me(auth);
        CandidateProfile profile = profileService.getOrCreate(user);
        Resource resource = fileStorageService.load(profile.getCvStoredPath());
        String filename = profile.getCvOriginalName() == null ? "CV.pdf" : profile.getCvOriginalName();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(resource);
    }

    private ProfileRequest toForm(CandidateProfile profile) {
        ProfileRequest form = new ProfileRequest();
        form.setTitle(profile.getTitle());
        form.setPhone(profile.getPhone());
        form.setSummary(profile.getSummary());
        form.setExperience(profile.getExperience());
        form.setExperienceYears(profile.getExperienceYears());
        form.setEducation(profile.getEducation());
        form.setSkills(profile.getSkills());
        return form;
    }

    /* ---------------- Đơn ứng tuyển ---------------- */

    @GetMapping("/applications")
    public String applications(Authentication auth,
                               @RequestParam(required = false) String status,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "10") int size,
                               Model model) {
        User me = me(auth);
        ApplicationStatus parsedStatus = parseApplicationStatus(status);
        int safePage = Math.max(page, 0);
        int safeSize = java.util.Set.of(5, 10, 20).contains(size) ? size : 10;
        Pageable pageable = PageRequest.of(safePage, safeSize);
        Page<Application> result = applicationService.pageOfCandidate(me, parsedStatus, pageable);
        // Người dùng có thể đưa page quá xa khi dữ liệu thay đổi; quay về trang cuối hợp lệ.
        if (result.getTotalPages() > 0 && safePage >= result.getTotalPages()) {
            result = applicationService.pageOfCandidate(me, parsedStatus,
                    PageRequest.of(result.getTotalPages() - 1, safeSize));
        }
        decorateApplications(result.getContent());
        model.addAttribute("applications", result);
        model.addAttribute("activeStatus", parsedStatus);
        if (status != null && !status.isBlank() && parsedStatus == null) {
            model.addAttribute("filterError", "Trạng thái lọc không hợp lệ. Vui lòng chọn lại từ danh sách.");
        }
        model.addAttribute("statuses", ApplicationStatus.values());
        model.addAttribute("now", LocalDateTime.now(clock));
        return "candidate/applications";
    }

    private void decorateApplications(java.util.List<Application> applications) {
        applications.forEach(a -> {
            a.setJobPubliclyAvailable(jobService.isPubliclyAvailable(a.getJob()));
            a.setJobAvailabilityLabel(jobService.publicAvailabilityLabel(a.getJob()));
        });
    }

    @GetMapping("/applications/{id}/cv")
    public ResponseEntity<Resource> downloadApplicationCv(@PathVariable Long id,
                                                           @RequestParam(defaultValue = "false") boolean inline,
                                                           Authentication auth) {
        Application application = applicationService.findByIdForCandidate(id, me(auth));
        if (application.getSnapshotCvStoredPath() == null || application.getSnapshotCvStoredPath().isBlank()) {
            throw new ResourceNotFoundException("Đơn ứng tuyển này không có CV snapshot.");
        }
        Resource resource;
        try {
            resource = fileStorageService.load(application.getSnapshotCvStoredPath());
        } catch (BadRequestException ex) {
            throw new ResourceNotFoundException("CV đã nộp không còn tồn tại trên máy chủ.");
        }
        String filename = safeSnapshotFilename(application.getSnapshotCvOriginalName());
        ContentDisposition disposition = inline
                ? ContentDisposition.inline().filename(filename, java.nio.charset.StandardCharsets.UTF_8).build()
                : ContentDisposition.attachment().filename(filename, java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    private String safeSnapshotFilename(String originalName) {
        if (originalName == null || originalName.isBlank()) return "CV-snapshot.pdf";
        String safe = originalName.replace('\\', '_').replace('/', '_')
                .replaceAll("[\\x00-\\x1F\\x7F]", "_").trim();
        return safe.isBlank() ? "CV-snapshot.pdf" : safe;
    }

    /* ---------------- Hành động ---------------- */

    @GetMapping("/apply/{jobId}")
    public String applyPage(@PathVariable Long jobId, Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        try {
            Job job = jobService.openJob(jobId);
            if (applicationService.hasApplied(me.getId(), jobId)) {
                ra.addFlashAttribute("info", "Bạn đang có một đơn ứng tuyển chưa kết thúc cho tin này.");
                return "redirect:/candidate/applications";
            }
            if (!applicationService.canReapply(me.getId(), jobId)
                    && applicationService.hasPreviousApplication(me.getId(), jobId)) {
                ra.addFlashAttribute("info", "Bạn đã được tuyển cho vị trí này nên không thể nộp lại hồ sơ.");
                return "redirect:/candidate/applications";
            }
            CandidateProfile profile = profileService.getOrCreate(me);
            model.addAttribute("job", job);
            model.addAttribute("profile", profile);
            if (!model.containsAttribute("form")) model.addAttribute("form", toForm(profile));
            model.addAttribute("missingFields", profileService.missingRequiredFields(me));
            model.addAttribute("profileComplete", profile.getCompletionPercent() == 100);
            model.addAttribute("reapply", applicationService.hasPreviousApplication(me.getId(), jobId));
            return "candidate/apply";
        } catch (ResourceNotFoundException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/jobs";
        }
    }

    @PostMapping("/apply/{jobId}/profile")
    public String applyUsingProfile(@PathVariable Long jobId,
                                    @Valid @ModelAttribute("form") ProfileRequest form,
                                    BindingResult binding,
                                    @RequestParam(required = false) String coverNote,
                                    Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        try {
            Job job = jobService.openJob(jobId);
            CandidateProfile profile = profileService.getOrCreate(me);
            if (!validCoverNote(coverNote, model)) {
                return applyModel(job, me, form, model);
            }
            if (binding.hasErrors()) {
                return applyModel(job, me, form, model);
            }
            profileService.updateFromForm(me, form);
            profile = profileService.getOrCreate(me);
            if (profile.getCompletionPercent() < 100) {
                model.addAttribute("errorMessage", "Hồ sơ website chưa đầy đủ. Hãy bổ sung các trường còn thiếu trước khi gửi đơn.");
                return applyModel(job, me, toForm(profile), model);
            }
            applicationService.apply(job, me, coverNote);
            ra.addFlashAttribute("success", "Đã gửi đơn bằng hồ sơ trên website. Thông tin hiện tại đã được lưu vào hồ sơ của bạn.");
            return "redirect:/candidate/applications";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            try {
                Job job = jobService.openJob(jobId);
                return applyModel(job, me, toForm(profileService.getOrCreate(me)), model);
            } catch (Exception ignored) {
                ra.addFlashAttribute("error", ex.getMessage());
                return "redirect:/jobs/" + jobId;
            }
        }
    }

    @PostMapping("/apply/{jobId}/cv")
    public String applyUsingUploadedCv(@PathVariable Long jobId,
                                       @RequestParam(required = false) MultipartFile cv,
                                       @RequestParam(required = false) String coverNote,
                                       Authentication auth, Model model, RedirectAttributes ra) {
        User me = me(auth);
        try {
            Job job = jobService.openJob(jobId);
            if (!validCoverNote(coverNote, model)) {
                model.addAttribute("coverNoteValue", coverNote == null ? "" : coverNote);
                return applyModel(job, me, toForm(profileService.getOrCreate(me)), model);
            }
            applicationService.applyWithUploadedCv(job, me, coverNote, cv);
            ra.addFlashAttribute("success", "Đã gửi đơn kèm CV PDF tải từ máy. Theo dõi trạng thái trong mục Đơn ứng tuyển.");
            return "redirect:/candidate/applications";
        } catch (IllegalArgumentException ex) {
            try {
                Job job = jobService.openJob(jobId);
                model.addAttribute("cvError", ex.getMessage());
                return applyModel(job, me, toForm(profileService.getOrCreate(me)), model);
            } catch (Exception ignored) {
                ra.addFlashAttribute("error", ex.getMessage());
                return "redirect:/candidate/apply/" + jobId;
            }
        }
    }

    private boolean validCoverNote(String coverNote, Model model) {
        String value = coverNote == null ? "" : coverNote.trim();
        if (value.length() > 1000) {
            model.addAttribute("coverNoteError", "Thư giới thiệu không được vượt quá 1000 ký tự.");
            model.addAttribute("coverNoteValue", coverNote);
            return false;
        }
        return true;
    }

    private String applyModel(Job job, User user, ProfileRequest form, Model model) {
        CandidateProfile profile = profileService.getOrCreate(user);
        model.addAttribute("job", job);
        model.addAttribute("profile", profile);
        model.addAttribute("form", form);
        model.addAttribute("missingFields", profileService.missingRequiredFields(user));
        model.addAttribute("profileComplete", profile.getCompletionPercent() == 100);
        return "candidate/apply";
    }

    @PostMapping("/applications/{id}/withdraw")
    public String withdraw(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            User candidate = me(auth);
            var app = applicationService.findByIdForCandidate(id, candidate);
            if (app.getStatus() == ApplicationStatus.OFFER && app.getOffer() != null) {
                boolean accepted = offerService.decline(app.getOffer().getId(), candidate);
                ra.addFlashAttribute(accepted ? "success" : "error", accepted ? "Đã từ chối đề nghị làm việc." : "Offer đã hết hạn; đơn ứng tuyển đã được đóng.");
            } else {
                applicationService.withdraw(id, candidate);
                ra.addFlashAttribute("success", "Đã cập nhật đơn: bạn đã rút khỏi quy trình tuyển dụng này.");
            }
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/candidate/applications";
    }

    @PostMapping("/applications/{id}/accept")
    public String acceptOffer(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            User candidate = me(auth);
            var app = applicationService.findByIdForCandidate(id, candidate);
            if (app.getOffer() != null) {
                boolean accepted = offerService.accept(app.getOffer().getId(), candidate);
                if (!accepted) { ra.addFlashAttribute("error", "Offer không còn hiệu lực; đơn ứng tuyển đã được đóng do tin đã hết hạn hoặc đủ số lượng tuyển."); return "redirect:/candidate/applications"; }
            } else {
                applicationService.acceptOffer(id, candidate);
            }
            ra.addFlashAttribute("success", "Chúc mừng! Bạn đã chấp nhận đề nghị làm việc.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/candidate/applications";
    }

    @PostMapping("/interviews/{id}/confirm")
    public String confirmInterview(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try { interviewService.confirmByCandidate(id, me(auth)); ra.addFlashAttribute("success", "Bạn đã xác nhận lịch phỏng vấn."); }
        catch (IllegalArgumentException ex) { ra.addFlashAttribute("error", ex.getMessage()); }
        return "redirect:/candidate/applications";
    }

    @PostMapping("/interviews/{id}/decline")
    public String declineInterview(@PathVariable Long id, @RequestParam(required = false) String reason, Authentication auth, RedirectAttributes ra) {
        String normalized = reason == null ? "" : reason.trim();
        if (normalized.isBlank()) {
            ra.addFlashAttribute("declineErrorId", id);
            ra.addFlashAttribute("declineReasonValue", normalized);
            ra.addFlashAttribute("declineReasonError", "Vui lòng nhập lý do không thể tham dự.");
            return "redirect:/candidate/applications";
        }
        if (normalized.length() > 1000) {
            ra.addFlashAttribute("declineErrorId", id);
            ra.addFlashAttribute("declineReasonValue", normalized);
            ra.addFlashAttribute("declineReasonError", "Lý do không được vượt quá 1000 ký tự.");
            return "redirect:/candidate/applications";
        }
        try {
            interviewService.declineByCandidate(id, me(auth), normalized);
            ra.addFlashAttribute("success", "Đã gửi phản hồi không thể tham dự. Nhà tuyển dụng sẽ xử lý lịch mới.");
        } catch (FieldValidationException ex) {
            if ("reason".equals(ex.getField())) {
                ra.addFlashAttribute("declineErrorId", id);
                ra.addFlashAttribute("declineReasonValue", normalized);
                ra.addFlashAttribute("declineReasonError", ex.getMessage());
            } else {
                ra.addFlashAttribute("error", ex.getMessage());
            }
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/candidate/applications";
    }

    @PostMapping("/interviews/{id}/reschedule")
    public String requestReschedule(@PathVariable Long id,
                                    @RequestParam(required = false) String requestedAt,
                                    @RequestParam(required = false) String reason,
                                    Authentication auth, RedirectAttributes ra) {
        String normalizedReason = reason == null ? "" : reason.trim();
        LocalDateTime parsed = parseRequestedDate(requestedAt);
        if (parsed == null) {
            ra.addFlashAttribute("interviewErrorId", id);
            ra.addFlashAttribute("interviewRequestedAtValue", requestedAt);
            ra.addFlashAttribute("interviewReasonValue", reason);
            ra.addFlashAttribute("interviewRequestedAtError", "Vui lòng chọn ngày/giờ đổi lịch đúng định dạng.");
            return "redirect:/candidate/applications";
        }
        if (normalizedReason.isBlank()) {
            ra.addFlashAttribute("interviewErrorId", id);
            ra.addFlashAttribute("interviewRequestedAtValue", requestedAt);
            ra.addFlashAttribute("interviewReasonValue", normalizedReason);
            ra.addFlashAttribute("interviewReasonError", "Vui lòng nhập lý do đổi lịch.");
            return "redirect:/candidate/applications";
        }
        if (normalizedReason.length() > 1000) {
            ra.addFlashAttribute("interviewErrorId", id);
            ra.addFlashAttribute("interviewRequestedAtValue", requestedAt);
            ra.addFlashAttribute("interviewReasonValue", normalizedReason);
            ra.addFlashAttribute("interviewReasonError", "Lý do không được vượt quá 1000 ký tự.");
            return "redirect:/candidate/applications";
        }
        try {
            interviewService.requestReschedule(id, me(auth), parsed, normalizedReason);
            ra.addFlashAttribute("success", "Đã gửi yêu cầu đổi lịch cho nhà tuyển dụng.");
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("interviewErrorId", id);
            ra.addFlashAttribute("interviewRequestedAtValue", requestedAt);
            ra.addFlashAttribute("interviewReasonValue", reason);
            if (ex instanceof FieldValidationException fieldError && "requestedAt".equals(fieldError.getField())) {
                ra.addFlashAttribute("interviewRequestedAtError", ex.getMessage());
            } else {
                ra.addFlashAttribute("error", ex.getMessage());
            }
        }
        return "redirect:/candidate/applications";
    }

    private LocalDateTime parseRequestedDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDateTime.parse(raw.trim(), DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private ApplicationStatus parseApplicationStatus(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return ApplicationStatus.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return null; }
    }

    @PostMapping("/save/{jobId}")
    public String toggleSave(@PathVariable Long jobId,
                             @RequestParam(required = false) String back,
                             Authentication auth,
                             RedirectAttributes ra) {
        try {
            User user = me(auth);
            if (savedJobService.isSaved(user.getId(), jobId)) {
                // Đã lưu thì luôn cho bỏ lưu, kể cả khi tin đã đóng/hết hạn.
                savedJobService.unsave(user, jobId);
                ra.addFlashAttribute("success", "Đã bỏ lưu tin.");
            } else {
                Job job = jobService.openJob(jobId);
                savedJobService.toggle(user, job);
                ra.addFlashAttribute("success", "Đã lưu tin vào danh sách của bạn.");
            }
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:" + safeLocalPath(back, "/jobs");
    }

    /** Chỉ cho phép redirect tới URL nội bộ, tránh open redirect. */
    static String safeLocalPath(String back, String fallback) {
        if (back == null || !back.startsWith("/") || back.startsWith("//") || back.startsWith("/\\")
                || back.contains("://") || back.contains("\r") || back.contains("\n")) {
            return fallback;
        }
        return back;
    }
}
