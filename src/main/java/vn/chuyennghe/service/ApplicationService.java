package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.hibernate.Hibernate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ProfileIncompleteException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.event.CandidateAccountLockedEvent;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IOfferRepository;

import java.time.LocalDateTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicationService {
    public static final int MIN_PROFILE_PERCENT = 100;

    /** Các trạng thái còn sống: chỉ cần một application ở đây là không được reapply. */
    private static final java.util.EnumSet<ApplicationStatus> OPEN_APPLICATION_STATUSES =
            java.util.EnumSet.of(
                    ApplicationStatus.SUBMITTED,
                    ApplicationStatus.SCREENING,
                    ApplicationStatus.INTERVIEW,
                    ApplicationStatus.OFFER);

    private final IApplicationRepository applicationRepository;
    private final ICandidateProfileRepository profileRepository;
    private final FileStorageService fileStorageService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final IOfferRepository offerRepository;
    private final IInterviewRepository interviewRepository;
    private final IJobRepository jobRepository;
    private final UserService userService;
    private final IApplicationStatusHistoryRepository statusHistoryRepository;
    private final Clock clock;

    @Transactional
    public Application apply(Job job, User candidate, String coverNote) {
        // Job lock serializes new applications for the same vacancy; the DB allows
        // multiple terminal attempts while permitting only one open attempt.
        Job lockedJob = lockJobForRecruitment(job);
        validateApplyBase(lockedJob, candidate);
        preventDuplicate(lockedJob, candidate);
        CandidateProfile profile = profileRepository.findByUser(candidate).orElse(null);
        if (profile == null || profile.getCompletionPercent() < MIN_PROFILE_PERCENT) {
            throw new ProfileIncompleteException("Hồ sơ website chưa đầy đủ 100%. Hãy hoàn thiện hồ sơ trước khi gửi đơn.");
        }
        Application app = baseApplication(lockedJob, candidate, ApplicationSubmissionType.WEB_PROFILE, coverNote);
        app.setSnapshotName(candidate.getFullName());
        copyProfileSnapshot(app, profile);
        try {
            Application saved = applicationRepository.saveAndFlush(app);
            recordStatusHistory(saved, null, ApplicationStatus.SUBMITTED, candidate, "Nộp hồ sơ");
            if (profile.getCvStoredPath() != null) saved.setSnapshotCvStoredPath(fileStorageService.copyForApplication(profile.getCvStoredPath(), saved.getId()));
            notifyAndAuditSubmission(saved, candidate, lockedJob);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            throw new BadRequestException("Không thể lưu đơn ứng tuyển do dữ liệu không hợp lệ hoặc xung đột dữ liệu.");
        }
    }

    @Transactional
    public Application applyWithUploadedCv(Job job, User candidate, String coverNote, MultipartFile cv) {
        // Job lock serializes new applications for the same vacancy; the DB allows
        // multiple terminal attempts while permitting only one open attempt.
        Job lockedJob = lockJobForRecruitment(job);
        validateApplyBase(lockedJob, candidate);
        preventDuplicate(lockedJob, candidate);
        if (cv == null || cv.isEmpty()) throw new BadRequestException("Vui lòng chọn file CV PDF từ máy trước khi gửi đơn.");
        CandidateProfile profile = profileRepository.findByUser(candidate).orElse(null);
        Application app = baseApplication(lockedJob, candidate, ApplicationSubmissionType.UPLOADED_CV, coverNote);
        app.setSnapshotName(candidate.getFullName());
        if (profile != null) copyProfileSnapshot(app, profile);
        String storedPath = null;
        try {
            Application saved = applicationRepository.saveAndFlush(app);
            recordStatusHistory(saved, null, ApplicationStatus.SUBMITTED, candidate, "Nộp hồ sơ bằng CV tải lên");
            FileStorageService.StoredFile stored = fileStorageService.storeApplicationCv(cv, saved.getId());
            storedPath = stored.storedPath();
            saved.setSnapshotCvOriginalName(stored.originalName());
            saved.setSnapshotCvStoredPath(storedPath);
            notifyAndAuditSubmission(saved, candidate, lockedJob);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            fileStorageService.deleteQuietly(storedPath);
            throw new BadRequestException("Không thể lưu đơn ứng tuyển do dữ liệu không hợp lệ hoặc xung đột dữ liệu.");
        } catch (RuntimeException ex) {
            fileStorageService.deleteQuietly(storedPath);
            throw ex;
        }
    }

    private Application baseApplication(Job job, User candidate, ApplicationSubmissionType submissionType, String coverNote) {
        String normalizedCoverNote = coverNote == null ? "" : coverNote.trim();
        if (normalizedCoverNote.length() > 1000) {
            throw new BadRequestException("Thư giới thiệu không được vượt quá 1000 ký tự.");
        }
        Application app = new Application();
        app.setJob(job); app.setCandidate(candidate); app.setSubmissionType(submissionType);
        app.setSnapshotJobTitle(job.getTitle());
        app.setSnapshotCompanyName(job.getCompany() == null ? null : job.getCompany().getName());
        app.setSnapshotJobLocation(job.getLocation());
        app.setSnapshotEmploymentType(job.getEmploymentType() == null ? null : job.getEmploymentType().name());
        app.setSnapshotSalaryText(job.getSalaryText());
        app.setCoverNote(normalizedCoverNote);
        LocalDateTime now = LocalDateTime.now(clock);
        app.setAppliedAt(now);
        app.setUpdatedAt(now);
        app.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn ứng tuyển", ApplicationEvent.EventState.CURRENT, now));
        app.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SCREENING, "Nhà tuyển dụng xem hồ sơ", ApplicationEvent.EventState.NONE, null));
        app.addEvent(new ApplicationEvent(ApplicationEvent.CODE_INTERVIEW, "Phỏng vấn", ApplicationEvent.EventState.NONE, null));
        app.addEvent(new ApplicationEvent(ApplicationEvent.CODE_RESULT, "Kết quả cuối cùng", ApplicationEvent.EventState.NONE, null));
        return app;
    }

    private void copyProfileSnapshot(Application app, CandidateProfile profile) {
        app.setSnapshotTitle(profile.getTitle()); app.setSnapshotPhone(profile.getPhone()); app.setSnapshotEmail(app.getCandidate().getEmail());
        app.setSnapshotSkills(profile.getSkills()); app.setSnapshotExperience(profile.getExperience());
        app.setSnapshotExperienceYears(profile.getExperienceYears());
        app.setSnapshotSummary(profile.getSummary()); app.setSnapshotEducation(profile.getEducation());
        app.setSnapshotCvOriginalName(profile.getCvOriginalName());
    }

    private void validateApplyBase(Job job, User candidate) {
        if (candidate == null || !candidate.isCandidate()) throw new BadRequestException("Chỉ tài khoản ứng viên mới được ứng tuyển.");
        if (job == null || job.getStatus() != JobStatus.ACTIVE || job.getCompany() == null || !job.getCompany().isVerified()) throw new BadRequestException("Tin tuyển dụng này hiện không nhận hồ sơ.");
        if (job.getCreatedBy() != null && job.getCreatedBy().getStatus() == UserStatus.LOCKED) throw new BadRequestException("Tin tuyển dụng này tạm thời không nhận hồ sơ.");
        if (job.isDeadlinePassedAt(LocalDate.now(clock))) throw new BadRequestException("Tin này đã hết hạn nhận hồ sơ.");
        if (job.getQuantity() > 0 && applicationRepository.countByJobIdAndStatus(job.getId(), ApplicationStatus.ACCEPTED) >= job.getQuantity()) throw new BadRequestException("Tin đã đủ số lượng cần tuyển.");
    }
    private void preventDuplicate(Job job, User candidate) {
        if (applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(
                job.getId(), candidate.getId(), OPEN_APPLICATION_STATUSES)) {
            throw new BadRequestException("Bạn đang có một đơn ứng tuyển chưa kết thúc cho tin này. Hãy hoàn tất hoặc rút đơn hiện tại trước khi nộp lại.");
        }

        // Đã được tuyển (ACCEPTED) thì không được tạo thêm attempt cho chính Job.
        Optional<Application> latest = applicationRepository
                .findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job.getId(), candidate.getId());
        if (latest.isPresent() && latest.get().getStatus() == ApplicationStatus.ACCEPTED) {
            throw new BadRequestException("Bạn đã được tuyển cho vị trí này nên không thể nộp lại hồ sơ.");
        }
    }

    private void notifyAndAuditSubmission(Application saved, User candidate, Job job) {
        User recipient = userService.recruitmentNotificationRecipient(job.getCompany(), job.getCreatedBy());
        if (recipient != null) notificationService.notify(recipient, NotificationType.APPLICATION_STATUS, "Có ứng viên mới", candidate.getFullName() + " vừa ứng tuyển vị trí “" + job.getTitle() + "”.", "/employer/candidates?jobId=" + job.getId());
        notificationService.applicationStatus(saved, ApplicationStatus.SUBMITTED, "Hệ thống đã nhận đơn và chuyển hồ sơ tới nhà tuyển dụng.");
        auditLogService.record(candidate, "SUBMIT_APPLICATION", "APPLICATION", saved.getId(), null, ApplicationStatus.SUBMITTED.name(), "Nộp hồ sơ bằng " + saved.getSubmissionType().getLabel());
    }

    @Transactional
    public void withdraw(Long applicationId, User candidate) {
        // Thứ tự khóa chuẩn của toàn hệ thống: Job trước, rồi mới tới Application/Offer.
        lockJobForApplication(applicationId);
        Application app = ownedBy(applicationId, candidate);
        if (app.getStatus().isTerminal()) throw new BadRequestException("Đơn đã kết thúc và không thể rút.");
        // OFFER phải đi qua cùng lock order Job -> Offer như accept/decline để không mở
        // thêm một đường ghi cạnh tranh có thể đảo thứ tự khóa.
        if (app.getStatus() == ApplicationStatus.OFFER) {
            if (app.getOffer() == null || app.getOffer().getId() == null
                    || app.getOffer().getStatus() != OfferStatus.PENDING) {
                throw new BadRequestException("Đơn đang ở trạng thái offer nhưng không còn offer hợp lệ để từ chối.");
            }
            declineOffer(app.getOffer().getId(), candidate);
            return;
        }
        String detail = "Ứng viên đã rút đơn ứng tuyển";
        transition(app, ApplicationStatus.WITHDRAWN, detail, candidate, false, null);
        User recipient = userService.recruitmentNotificationRecipient(app.getJob().getCompany(), app.getJob().getCreatedBy());
        if (recipient != null) notificationService.notify(recipient, NotificationType.APPLICATION_STATUS, "Ứng viên đã rút đơn", candidate.getFullName() + " đã rút đơn cho vị trí “" + app.getJob().getTitle() + "”.", "/employer/candidates?jobId=" + app.getJob().getId());
    }

    @Transactional
    public boolean acceptOffer(Long applicationId, User candidate) {
        return acceptOffer(applicationId, candidate, null);
    }

    /**
     * Accept an offer with the canonical lock order: Job first, then Offer.
     * This serializes all offer acceptance operations for the same vacancy and
     * prevents the Job -> Offer / Offer -> Job deadlock pattern.
     */
    @Transactional
    public boolean acceptOffer(Long applicationId, User candidate, Long expectedOfferId) {
        Job lockedJob = lockJobForApplication(applicationId);
        Application app = ownedBy(applicationId, candidate);

        Offer offer = offerRepository.findByApplicationIdForUpdate(applicationId)
                .orElseThrow(() -> new BadRequestException("Đơn này chưa có đề nghị làm việc hợp lệ để chấp nhận."));
        if (expectedOfferId != null && !expectedOfferId.equals(offer.getId())) {
            throw new BadRequestException("Đề nghị làm việc đã thay đổi. Vui lòng tải lại trang.");
        }
        if (offer.getStatus() != OfferStatus.PENDING) {
            throw new BadRequestException("Đề nghị này không còn ở trạng thái chờ ứng viên phản hồi.");
        }
        if (app.getStatus() != ApplicationStatus.OFFER) {
            throw new BadRequestException("Chỉ có thể chấp nhận khi đơn đang ở trạng thái đề nghị làm việc.");
        }
        if (offer.isExpiredAt(LocalDateTime.now(clock))) {
            expireOfferApplication(app, "Offer đã hết hạn trước khi ứng viên phản hồi.");
            return false;
        }
        if (lockedJob.getQuantity() > 0
                && applicationRepository.countByJobIdAndStatus(lockedJob.getId(), ApplicationStatus.ACCEPTED) >= lockedJob.getQuantity()) {
            closeOfferApplicationDueToHeadcount(app, lockedJob);
            return false;
        }

        transition(app, ApplicationStatus.ACCEPTED, "Ứng viên đã chấp nhận đề nghị làm việc", candidate, true, null);
        offer.setStatus(OfferStatus.ACCEPTED);
        offer.setUpdatedAt(LocalDateTime.now(clock));
        User acceptRecipient = userService.recruitmentNotificationRecipient(lockedJob.getCompany(), lockedJob.getCreatedBy());
        if (acceptRecipient != null) {
            notificationService.notify(acceptRecipient, NotificationType.OFFER, "Ứng viên đã nhận offer",
                    candidate.getFullName() + " đã chấp nhận đề nghị cho vị trí “" + lockedJob.getTitle() + "”.",
                    "/employer/candidates?jobId=" + lockedJob.getId());
        }
        reconcileHeadcountLocked(lockedJob);
        return true;
    }

    public Application findByIdForCandidate(Long applicationId, User candidate) { return ownedBy(applicationId, candidate); }
    public Application findByIdForCompany(Long applicationId, User employer) { userService.assertCanManageCompany(employer); Application app=load(applicationId); checkCompany(app, employer.getCompany().getId()); return app; }

    public Application findByIdForCompanyView(Long applicationId, User employer) {
        userService.assertCanViewCandidates(employer);
        Application app = load(applicationId);
        checkCompany(app, employer.getCompany().getId());
        if (employer.isInterviewer() && !interviewRepository.existsByApplicationIdAndInterviewerUserId(applicationId, employer.getId())) {
            throw new BadRequestException("Interviewer chỉ được xem ứng viên thuộc vòng phỏng vấn được phân công cho mình.");
        }
        return app;
    }
    public Interview findInterview(Long applicationId) { return interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(load(applicationId)).orElse(null); }

    public List<Interview> interviewsOf(Long applicationId, User actor) {
        Application app = load(applicationId);
        if (actor.isCandidate()) {
            ownedBy(applicationId, actor);
            return interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app);
        }
        userService.assertCanViewInterviews(actor);
        checkCompany(app, actor.getCompany().getId());
        var rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app);
        if (actor.isInterviewer()) {
            rounds = rounds.stream()
                    .filter(i -> i.getInterviewerUser() != null && actor.getId().equals(i.getInterviewerUser().getId()))
                    .toList();
        }
        return rounds;
    }
    public org.springframework.data.domain.Page<Application> pageOfCandidate(User candidate, ApplicationStatus status, org.springframework.data.domain.Pageable pageable) {
        org.springframework.data.domain.Page<Application> page = status == null
                ? applicationRepository.findByCandidateOrderByAppliedAtDesc(candidate, pageable)
                : applicationRepository.findByCandidateAndStatusOrderByAppliedAtDesc(candidate, status, pageable);
        initializeCandidateHistory(page.getContent());
        return page;
    }

    /**
     * open-in-view=false nên trang ứng viên phải khởi tạo lịch sử ngay trong transaction.
     * events/interviews đều là List bag nên không JOIN FETCH cùng lúc; @BatchSize gom các
     * collection cùng loại thành các query batch, tránh cả LazyInitializationException,
     * MultipleBagFetchException và mô hình N+1 thực sự.
     */
    private void initializeCandidateHistory(List<Application> applications) {
        for (Application application : applications) {
            Hibernate.initialize(application.getEvents());
            Hibernate.initialize(application.getInterviews());
            application.getInterviews().forEach(interview ->
                    Hibernate.initialize(interview.getInterviewerUser()));
        }
    }
    public boolean hasApplied(Long userId, Long jobId) {
        return applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(
                jobId, userId, OPEN_APPLICATION_STATUSES);
    }

    /**
     * Cho biết ứng viên có thể nộp một attempt mới cho job hay không.
     * Application cũ phải ở trạng thái terminal; ACCEPTED vẫn chặn reapply.
     */
    public boolean canReapply(Long userId, Long jobId) {
        if (userId == null || jobId == null) return false;
        if (applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(jobId, userId, OPEN_APPLICATION_STATUSES)) {
            return false;
        }
        return applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(jobId, userId)
                .map(app -> app.getStatus() != ApplicationStatus.ACCEPTED)
                .orElse(true);
    }

    /** Có lịch sử application cho Job này hay chưa (dùng để hiển thị "Ứng tuyển lại"). */
    public boolean hasPreviousApplication(Long userId, Long jobId) {
        return userId != null && jobId != null
                && applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(jobId, userId).isPresent();
    }

    public List<Application> latestOfCandidate(User candidate) { return applicationRepository.findTop5ByCandidateOrderByAppliedAtDesc(candidate); }
    public long countOfCandidate(User candidate) { return applicationRepository.countByCandidate(candidate); }
    public long countOfCandidateByStatus(User candidate, ApplicationStatus status) { return applicationRepository.countByCandidateAndStatus(candidate, status); }
    public List<Application> ofCompany(User employer) { userService.assertCanViewCandidates(employer); return applicationRepository.findByJobCompanyIdOrderByAppliedAtDesc(employer.getCompany().getId()); }
    public List<Application> ofCompany(User employer, Long jobId, ApplicationStatus status) { return ofCompany(employer).stream().filter(a -> jobId==null || a.getJob().getId().equals(jobId)).filter(a -> status==null || a.getStatus()==status).toList(); }
    public long countOfCompany(User employer) { userService.assertCanViewCandidates(employer); return applicationRepository.countByJobCompanyId(employer.getCompany().getId()); }

    /** Dashboard counters query trực tiếp DB, tránh load toàn bộ Application chỉ để đếm. */
    public long countOfCompany(Long companyId) {
        return companyId == null ? 0L : applicationRepository.countByCompanyId(companyId);
    }

    public long countOfCompanyByStatusIn(Long companyId, java.util.Collection<ApplicationStatus> statuses) {
        return companyId == null || statuses == null || statuses.isEmpty()
                ? 0L : applicationRepository.countByCompanyIdAndStatusIn(companyId, statuses);
    }

    public List<Application> recentOfCompany(Long companyId) {
        return companyId == null ? List.of() : applicationRepository.findTop5ByJobCompanyIdOrderByAppliedAtDesc(companyId);
    }

    /**
     * Khi tài khoản ứng viên bị khóa, các application đang mở phải dừng lại một cách có kiểm soát.
     * Không giữ application ở trạng thái đang xử lý vì ứng viên không còn khả năng phản hồi hợp lệ.
     * Các lịch phỏng vấn hoạt động bị hủy, offer đang chờ bị hủy và bộ phận tuyển dụng được báo.
     * Event được xử lý đồng bộ trong transaction lock account.
     */
    @EventListener
    @Transactional
    public void handleCandidateAccountLocked(CandidateAccountLockedEvent event) {
        if (event == null || event.candidateId() == null) return;
        final String reason = "Tài khoản ứng viên đã bị tạm khoá nên quy trình tuyển dụng cho hồ sơ này được kết thúc.";
        User actor = event.actorId() == null ? null : userService.findByIdOrNull(event.actorId());

        List<Application> openApplications = applicationRepository.findOpenByCandidateId(
                event.candidateId(), OPEN_APPLICATION_STATUSES);
        openApplications = openApplications.stream()
                .filter(a -> a != null && a.getId() != null && a.getJob() != null && a.getJob().getId() != null)
                .sorted(java.util.Comparator.comparing(a -> a.getJob().getId()))
                .toList();
        for (Application snapshot : openApplications) {
            // Canonical recruitment lock order: Job -> Application -> Offer.
            // Khi một candidate có nhiều pipeline, lock Job theo id tăng dần để tránh tạo
            // lock-order ngược giữa các transaction xử lý hàng loạt.
            Job lockedJob = jobRepository.findByIdForUpdate(snapshot.getJob().getId()).orElse(null);
            if (lockedJob == null) continue;
            Application app = applicationRepository.findByIdForUpdate(snapshot.getId()).orElse(null);
            if (app == null || !OPEN_APPLICATION_STATUSES.contains(app.getStatus())) continue;

            if (app.getOffer() != null && app.getOffer().getId() != null
                    && app.getOffer().getStatus() == OfferStatus.PENDING) {
                Offer lockedOffer = offerRepository.findByApplicationIdForUpdate(app.getId()).orElse(null);
                if (lockedOffer != null && lockedOffer.getStatus() == OfferStatus.PENDING) {
                    lockedOffer.setStatus(OfferStatus.CANCELLED);
                    lockedOffer.setUpdatedAt(LocalDateTime.now(clock));
                }
            }

            app.setRejectionReason(reason);
            transition(app, ApplicationStatus.REJECTED, reason, actor, true, reason);

            User recipient = userService.recruitmentNotificationRecipient(
                    lockedJob.getCompany(), lockedJob.getCreatedBy());
            if (recipient != null) {
                notificationService.notify(recipient, NotificationType.ACCOUNT,
                        "Ứng viên bị khoá tài khoản",
                        "Tài khoản của ứng viên " + (app.getCandidate() == null ? "" : app.getCandidate().getFullName())
                                + " đã bị khoá. Hồ sơ ứng tuyển cho vị trí “" + lockedJob.getTitle()
                                + "” đã được kết thúc và các lịch/offer đang chờ đã được xử lý.",
                        "/employer/candidates?jobId=" + lockedJob.getId());
            }
            auditLogService.record(actor, "LOCKED_CANDIDATE_CLOSE_APPLICATION", "APPLICATION", app.getId(),
                    snapshot.getStatus() == null ? null : snapshot.getStatus().name(),
                    ApplicationStatus.REJECTED.name(), reason);
        }
    }

    /** Dashboard ứng viên theo đúng phạm vi role: Interviewer chỉ nhìn hồ sơ có vòng được phân công. */
    public List<Application> recentForDashboard(User viewer) {
        userService.assertCanViewCandidates(viewer);
        Long companyId = viewer.getCompany() == null ? null : viewer.getCompany().getId();
        if (companyId == null) return List.of();
        if (viewer.isInterviewer()) {
            return applicationRepository.findTop5AssignedToInterviewer(companyId, viewer.getId(),
                    org.springframework.data.domain.PageRequest.of(0, 5));
        }
        return applicationRepository.findTop5ByJobCompanyIdOrderByAppliedAtDesc(companyId);
    }

    public long countForDashboard(User viewer) {
        userService.assertCanViewCandidates(viewer);
        Long companyId = viewer.getCompany() == null ? null : viewer.getCompany().getId();
        if (companyId == null) return 0L;
        return viewer.isInterviewer()
                ? applicationRepository.countAssignedToInterviewer(companyId, viewer.getId())
                : applicationRepository.countByCompanyId(companyId);
    }

    public long countNewForDashboard(User viewer) {
        userService.assertCanViewCandidates(viewer);
        Long companyId = viewer.getCompany() == null ? null : viewer.getCompany().getId();
        if (companyId == null) return 0L;
        var statuses = java.util.List.of(ApplicationStatus.SUBMITTED, ApplicationStatus.SCREENING);
        return viewer.isInterviewer()
                ? applicationRepository.countAssignedToInterviewerAndStatusIn(companyId, viewer.getId(), statuses)
                : applicationRepository.countByCompanyIdAndStatusIn(companyId, statuses);
    }
    public org.springframework.data.domain.Page<Application> searchCompany(User employer, Long jobId, ApplicationStatus status, String keyword, String skill, String education, Integer minExperienceYears, Integer maxExperienceYears, Boolean shortlisted, Boolean favorite, Boolean talentPool, org.springframework.data.domain.Pageable pageable) {
        userService.assertCanViewCandidates(employer);
        Long interviewerId = employer.isInterviewer() ? employer.getId() : null;
        return applicationRepository.searchCompanyApplications(employer.getCompany().getId(), interviewerId, jobId, status, keyword, skill, education, minExperienceYears, maxExperienceYears, shortlisted, favorite, talentPool, pageable);
    }

    @Transactional
    public void updateStatus(Long applicationId, ApplicationStatus newStatus, User employer, String reason) { updateStatus(applicationId,newStatus,employer,reason,true); }
    @Transactional
    public void updateStatus(Long applicationId, ApplicationStatus newStatus, User employer, String reason, boolean notifyCandidate) {
        // INTERVIEW chỉ được đặt khi có lịch phỏng vấn, OFFER chỉ khi có bản ghi Offer:
        // hai bước này đi qua InterviewService/OfferService (markInterviewScheduled / markOfferSent).
        if (newStatus == ApplicationStatus.INTERVIEW || newStatus == ApplicationStatus.OFFER) {
            throw new BadRequestException(newStatus == ApplicationStatus.INTERVIEW
                    ? "Hãy lên lịch phỏng vấn để chuyển đơn sang bước Phỏng vấn."
                    : "Hãy gửi đề nghị làm việc để chuyển đơn sang bước Offer.");
        }
        changeStatusByEmployer(applicationId, newStatus, employer, reason, notifyCandidate);
    }

    /** Dành cho InterviewService: chuyển đơn sang INTERVIEW sau khi đã có lịch. */
    @Transactional
    public void markInterviewScheduled(Long applicationId, User employer) {
        changeStatusByEmployer(applicationId, ApplicationStatus.INTERVIEW, employer, null, false);
    }

    /** Dành cho OfferService: chuyển đơn sang OFFER sau khi đã lưu Offer. */
    @Transactional
    public void markOfferSent(Long applicationId, User employer) {
        Application app = load(applicationId);
        userService.assertCanManageCompany(employer);
        checkCompany(app, employer.getCompany().getId());
        Offer offer = offerRepository.findByApplicationId(app.getId()).orElse(null);
        if (offer == null || offer.getStatus() != OfferStatus.PENDING) {
            throw new BadRequestException("Không thể chuyển đơn sang Offer khi chưa có đề nghị làm việc đang chờ phản hồi.");
        }
        changeStatusByEmployer(applicationId, ApplicationStatus.OFFER, employer, null, false);
    }

    private void changeStatusByEmployer(Long applicationId, ApplicationStatus newStatus, User employer, String reason, boolean notifyCandidate) {
        userService.assertCanManageCompany(employer);
        if (newStatus == null || newStatus.isCandidateOnly()) throw new BadRequestException("Trạng thái cập nhật không hợp lệ.");
        // Cùng lock order Job -> Offer như accept/decline/expire. Nếu không, việc nhà tuyển dụng từ chối
        // đơn đang OFFER (khóa Application rồi Offer) có thể khóa chéo với ứng viên nhận offer (khóa Offer rồi Application).
        lockJobForApplication(applicationId);
        Application app=load(applicationId); checkCompany(app, employer.getCompany().getId());
        if (app.getStatus() == ApplicationStatus.OFFER) offerRepository.findByApplicationIdForUpdate(applicationId);
        if (newStatus == ApplicationStatus.REJECTED && (reason == null || reason.isBlank())) throw new FieldValidationException("reason", "Khi từ chối đơn, hãy nhập lý do/feedback để ứng viên biết cần cải thiện điều gì.");
        if (app.getStatus() == newStatus) return;
        String finalReason = reason == null ? null : reason.trim();
        if (newStatus == ApplicationStatus.REJECTED) app.setRejectionReason(finalReason);
        transition(app,newStatus, newStatus==ApplicationStatus.REJECTED ? finalReason : null, employer, notifyCandidate, finalReason);
        if (newStatus == ApplicationStatus.REJECTED && app.getOffer() != null && app.getOffer().getStatus() == OfferStatus.PENDING) { app.getOffer().setStatus(OfferStatus.CANCELLED); app.getOffer().setUpdatedAt(LocalDateTime.now(clock)); }
    }

    @Transactional
    public void expireOfferApplication(Application app, String reason) {
        if (app == null || app.getId() == null) return;
        // Scheduler/expiry must use the same canonical lock order as ACCEPT:
        // Job -> Offer. The passed Application may be a stale instance from the scheduler query.
        Job lockedJob = lockJobForApplication(app.getId());
        Application lockedApp = applicationRepository.findById(app.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + app.getId()));
        if (lockedApp.getStatus() != ApplicationStatus.OFFER) return;
        Offer lockedOffer = offerRepository.findByApplicationIdForUpdate(lockedApp.getId()).orElse(null);
        if (lockedOffer == null || lockedOffer.getStatus() != OfferStatus.PENDING) return;

        String finalReason = (reason == null || reason.isBlank())
                ? "Offer đã hết thời hạn phản hồi."
                : reason.trim();
        lockedOffer.setStatus(OfferStatus.EXPIRED);
        lockedOffer.setUpdatedAt(LocalDateTime.now(clock));
        lockedApp.setRejectionReason(finalReason);
        transition(lockedApp, ApplicationStatus.REJECTED, finalReason, null, true, finalReason);
        User expireRecipient = userService.recruitmentNotificationRecipient(lockedJob.getCompany(), lockedJob.getCreatedBy());
        if (expireRecipient != null) {
            notificationService.notify(expireRecipient, NotificationType.OFFER,
                    "Offer đã hết hạn",
                    "Offer cho “" + lockedJob.getTitle() + "” đã hết hạn và đơn ứng tuyển đã được đóng.",
                    "/employer/candidates?jobId=" + lockedJob.getId());
        }
        auditLogService.record(null, "EXPIRE_OFFER_AND_APPLICATION", "APPLICATION", lockedApp.getId(),
                ApplicationStatus.OFFER.name(), ApplicationStatus.REJECTED.name(), finalReason);
    }

    /**
     * Hết hạn đúng một offer theo lock order chuẩn Job -> Offer. Scheduler gọi từng offer một để
     * không giữ khóa Offer của job này khi đi xin khóa Job của job khác.
     *
     * @return true nếu offer thực sự được chuyển sang hết hạn.
     */
    @Transactional
    public boolean expireOverdueOffer(Long offerId) {
        if (offerId == null) return false;
        Offer snapshot = offerRepository.findById(offerId).orElse(null);
        if (snapshot == null || snapshot.getApplication() == null || snapshot.getApplication().getId() == null) return false;
        Long applicationId = snapshot.getApplication().getId();
        lockJobForApplication(applicationId);
        Offer locked = offerRepository.findByApplicationIdForUpdate(applicationId).orElse(null);
        if (locked == null || locked.getStatus() != OfferStatus.PENDING || !locked.isExpiredAt(LocalDateTime.now(clock))) return false;
        Application app = applicationRepository.findById(applicationId).orElse(null);
        if (app != null && app.getStatus() == ApplicationStatus.OFFER) {
            expireOfferApplication(app, "Offer đã hết thời hạn phản hồi.");
        } else {
            locked.setStatus(OfferStatus.EXPIRED);
            locked.setUpdatedAt(LocalDateTime.now(clock));
        }
        return true;
    }

    /**
     * Nhắc ứng viên đúng một lần khi offer còn tối đa {@code hoursBefore} giờ là hết hạn.
     * Dùng cùng lock order chuẩn Job -> Offer, nên không chạy chồng với accept/decline/expire:
     * nếu ứng viên vừa phản hồi hoặc offer vừa hết hạn thì trạng thái đã đổi và không nhắc nữa.
     *
     * @return true nếu thực sự đã gửi nhắc.
     */
    @Transactional
    public boolean remindOfferNearExpiry(Long offerId, int hoursBefore) {
        if (offerId == null) return false;
        Offer snapshot = offerRepository.findById(offerId).orElse(null);
        if (snapshot == null || snapshot.getApplication() == null || snapshot.getApplication().getId() == null) return false;
        Long applicationId = snapshot.getApplication().getId();
        lockJobForApplication(applicationId);
        Offer locked = offerRepository.findByApplicationIdForUpdate(applicationId).orElse(null);
        if (locked == null || locked.getStatus() != OfferStatus.PENDING || locked.getReminderSentAt() != null) return false;
        LocalDateTime now = LocalDateTime.now(clock);
        if (locked.getExpiresAt() == null || !locked.getExpiresAt().isAfter(now)
                || locked.getExpiresAt().isAfter(now.plusHours(hoursBefore))) return false;
        Application app = applicationRepository.findById(applicationId).orElse(null);
        if (app == null || app.getStatus() != ApplicationStatus.OFFER || app.getCandidate() == null) return false;

        locked.setReminderSentAt(now);
        String title = app.getJob() == null || app.getJob().getTitle() == null ? "vị trí tuyển dụng" : app.getJob().getTitle();
        notificationService.notify(app.getCandidate(), NotificationType.OFFER, "Nhắc hạn phản hồi offer",
                "Đề nghị làm việc cho vị trí “" + title + "” sẽ hết hạn lúc " + locked.getExpiresAtText()
                        + ". Hãy chấp nhận hoặc từ chối trước thời điểm này.",
                "/candidate/applications");
        return true;
    }

    /** Candidate từ chối offer với lock order chuẩn Job -> Offer. */
    @Transactional
    public boolean declineOffer(Long offerId, User candidate) {
        if (offerId == null || candidate == null || !candidate.isCandidate()) {
            throw new BadRequestException("Bạn không có quyền thao tác offer này.");
        }
        Offer snapshot = offerRepository.findById(offerId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đề nghị #" + offerId));
        Application snapshotApp = snapshot.getApplication();
        if (snapshotApp == null || snapshotApp.getId() == null) {
            throw new BadRequestException("Offer không gắn với đơn ứng tuyển hợp lệ.");
        }
        Job lockedJob = lockJobForApplication(snapshotApp.getId());
        Application lockedApp = applicationRepository.findById(snapshotApp.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshotApp.getId()));
        if (lockedApp.getCandidate() == null || !candidate.getId().equals(lockedApp.getCandidate().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác offer này.");
        }
        Offer lockedOffer = offerRepository.findByApplicationIdForUpdate(lockedApp.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer của đơn #" + lockedApp.getId()));
        if (lockedOffer.getId() == null || !offerId.equals(lockedOffer.getId())) {
            throw new BadRequestException("Offer đã được thay thế hoặc thay đổi. Vui lòng tải lại trang.");
        }
        if (lockedOffer.getStatus() != OfferStatus.PENDING) {
            throw new BadRequestException("Đề nghị này không còn ở trạng thái chờ ứng viên phản hồi.");
        }
        if (lockedOffer.isExpiredAt(LocalDateTime.now(clock))) {
            lockedOffer.setStatus(OfferStatus.EXPIRED);
            lockedOffer.setUpdatedAt(LocalDateTime.now(clock));
            if (lockedApp.getStatus() == ApplicationStatus.OFFER) {
                String reason = "Offer đã hết hạn trước khi ứng viên phản hồi.";
                lockedApp.setRejectionReason(reason);
                transition(lockedApp, ApplicationStatus.REJECTED, reason, null, true, reason);
                User expireRecipient = userService.recruitmentNotificationRecipient(lockedJob.getCompany(), lockedJob.getCreatedBy());
                if (expireRecipient != null) {
                    notificationService.notify(expireRecipient, NotificationType.OFFER,
                            "Offer đã hết hạn",
                            "Offer cho “" + lockedJob.getTitle() + "” đã hết hạn và đơn ứng tuyển đã được đóng.",
                            "/employer/candidates?jobId=" + lockedJob.getId());
                }
            }
            return false;
        }

        lockedOffer.setStatus(OfferStatus.DECLINED);
        lockedOffer.setUpdatedAt(LocalDateTime.now(clock));
        transition(lockedApp, ApplicationStatus.WITHDRAWN, "Ứng viên đã từ chối offer.", candidate, true, null);
        auditLogService.record(candidate, "DECLINE_OFFER", "OFFER", lockedOffer.getId(),
                OfferStatus.PENDING.name(), OfferStatus.DECLINED.name(), null);
        User declineRecipient = userService.recruitmentNotificationRecipient(lockedJob.getCompany(), lockedJob.getCreatedBy());
        if (declineRecipient != null) {
            notificationService.notify(declineRecipient, NotificationType.OFFER, "Ứng viên đã từ chối offer",
                    candidate.getFullName() + " đã từ chối đề nghị làm việc cho vị trí “" + lockedJob.getTitle() + "”.",
                    "/employer/candidates?jobId=" + lockedJob.getId());
        }
        return true;
    }

    @Transactional
    public void reconcileHeadcount(Job job) {
        if (job == null || job.getId() == null || job.getQuantity() <= 0) return;
        Job lockedJob = jobRepository.findByIdForUpdate(job.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng #" + job.getId()));
        reconcileHeadcountLocked(lockedJob);
    }

    /** Dùng cho scheduler: tự khóa Job theo id rồi đối soát headcount; không làm gì nếu job đã bị xoá. */
    @Transactional
    public void reconcileHeadcountByJobId(Long jobId) {
        if (jobId == null) return;
        Job lockedJob = jobRepository.findByIdForUpdate(jobId).orElse(null);
        if (lockedJob == null) return;
        reconcileHeadcountLocked(lockedJob);
    }

    /** Assumes the Job row is already locked by the current transaction. */
    private void reconcileHeadcountLocked(Job lockedJob) {
        if (lockedJob == null || lockedJob.getId() == null || lockedJob.getQuantity() <= 0) return;
        long accepted = applicationRepository.countByJobIdAndStatus(lockedJob.getId(), ApplicationStatus.ACCEPTED);
        if (accepted < lockedJob.getQuantity()) return;
        if (lockedJob.getStatus() != JobStatus.CLOSED) {
            JobStatus oldStatus = lockedJob.getStatus();
            JobStateMachine.transition(lockedJob, JobStatus.CLOSED);
            auditLogService.record(null, "AUTO_CLOSE_JOB_HEADCOUNT", "JOB", lockedJob.getId(),
                    oldStatus.name(), JobStatus.CLOSED.name(),
                    "Đã đủ " + lockedJob.getQuantity() + " người được nhận.");
        }
        for (Application other : applicationRepository.findByJobIdOrderByAppliedAtAsc(lockedJob.getId())) {
            if (other.getStatus() == ApplicationStatus.ACCEPTED
                    || other.getStatus() == ApplicationStatus.REJECTED
                    || other.getStatus() == ApplicationStatus.WITHDRAWN) continue;
            String reason = "Tin đã đủ " + lockedJob.getQuantity() + " vị trí cần tuyển nên hồ sơ này được đóng.";
            closeApplicationForHeadcount(other, reason, lockedJob, lockedJob.getCreatedBy());
        }
    }

    /**
     * Stops an in-flight recruitment pipeline because the employer/admin explicitly closed the job.
     * The deadline expiry path intentionally does NOT call this method: an expired job must only stop
     * new applications; existing candidates can still finish interview/offer processing.
     */
    @Transactional
    public int closeOpenPipelineForJob(Job job, String reason, User actor) {
        if (job == null || job.getId() == null) return 0;
        String finalReason = (reason == null || reason.isBlank())
                ? "Tin tuyển dụng đã được đóng nên quy trình tuyển dụng cho hồ sơ này kết thúc."
                : reason.trim();
        int closed = 0;
        for (Application app : applicationRepository.findByJobIdOrderByAppliedAtAsc(job.getId())) {
            if (app.getStatus() == ApplicationStatus.ACCEPTED
                    || app.getStatus() == ApplicationStatus.REJECTED
                    || app.getStatus() == ApplicationStatus.WITHDRAWN) continue;
            app.setRejectionReason(finalReason);
            if (app.getOffer() != null && app.getOffer().getStatus() == OfferStatus.PENDING) {
                app.getOffer().setStatus(OfferStatus.CANCELLED);
                app.getOffer().setUpdatedAt(LocalDateTime.now(clock));
            }
            transition(app, ApplicationStatus.REJECTED, finalReason, actor, true, finalReason);
            closed++;
        }
        return closed;
    }

    /** Notify existing candidates that the posting expired without terminating their pipeline. */
    @Transactional
    public int notifyExpiredPipeline(Job job) {
        if (job == null || job.getId() == null) return 0;
        int notified = 0;
        String title = job.getTitle() == null ? "tin tuyển dụng" : job.getTitle();
        for (Application app : applicationRepository.findByJobIdOrderByAppliedAtAsc(job.getId())) {
            if (app.getStatus() == ApplicationStatus.ACCEPTED
                    || app.getStatus() == ApplicationStatus.REJECTED
                    || app.getStatus() == ApplicationStatus.WITHDRAWN) continue;
            if (app.getCandidate() != null) {
                notificationService.notify(app.getCandidate(), NotificationType.JOB_MODERATION,
                        "Tin tuyển dụng đã hết hạn",
                        "Tin “" + title + "” đã hết hạn nhận hồ sơ mới. Quy trình xử lý đơn của bạn vẫn được tiếp tục.",
                        "/candidate/applications");
                notified++;
            }
        }
        return notified;
    }

    @Transactional
    public void closeOfferApplicationDueToHeadcount(Application app, Job job) {
        if (app == null || job == null || app.getStatus() != ApplicationStatus.OFFER) return;
        String reason = "Tin đã đủ " + job.getQuantity() + " vị trí cần tuyển nên offer này không còn hiệu lực.";
        closeApplicationForHeadcount(app, reason, job, null);
    }

    @Transactional
    public void closeApplicationForHeadcount(Application app, Job job, User actor) {
        if (app == null || job == null) return;
        String reason = "Tin đã đủ " + job.getQuantity() + " vị trí cần tuyển nên hồ sơ này được đóng.";
        closeApplicationForHeadcount(app, reason, job, actor);
    }

    private void closeApplicationForHeadcount(Application app, String reason, Job job, User actor) {
        if (app.getStatus() == ApplicationStatus.ACCEPTED
                || app.getStatus() == ApplicationStatus.REJECTED
                || app.getStatus() == ApplicationStatus.WITHDRAWN) return;
        app.setRejectionReason(reason);
        if (app.getOffer() != null && app.getOffer().getStatus() == OfferStatus.PENDING) {
            app.getOffer().setStatus(OfferStatus.CANCELLED);
            app.getOffer().setUpdatedAt(LocalDateTime.now(clock));
        }
        transition(app, ApplicationStatus.REJECTED, reason, actor == null ? job.getCreatedBy() : actor, true, reason);
    }

    private Job lockJobForRecruitment(Job job) {
        if (job == null || job.getId() == null) {
            throw new BadRequestException("Tin tuyển dụng không hợp lệ.");
        }
        return jobRepository.findByIdForUpdate(job.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Tin tuyển dụng không còn tồn tại."));
    }

    private Job lockJobForApplication(Long applicationId) {
        if (applicationId == null || applicationId <= 0) {
            throw new BadRequestException("Mã đơn ứng tuyển không hợp lệ.");
        }
        Long jobId = applicationRepository.findJobIdByApplicationId(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + applicationId));
        return jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Tin tuyển dụng của đơn không còn tồn tại."));
    }

    private void transition(Application app, ApplicationStatus next, String resultLabel, User actor, boolean notifyCandidate, String rejectionReason) {
        ApplicationStatus current=app.getStatus();
        if (!current.canTransitionTo(next)) throw new BadRequestException(current.isTerminal() ? "Đơn đã ở trạng thái cuối và không thể thay đổi." : "Không thể chuyển đơn từ “"+current.getLabel()+"” sang “"+next.getLabel()+"”.");
        LocalDateTime now=LocalDateTime.now(clock); app.setStatus(next); app.setUpdatedAt(now);
        recordStatusHistory(app, current, next, actor, resultLabel == null ? rejectionReason : resultLabel);
        app.getEvents().forEach(e->{ if(e.getState()==ApplicationEvent.EventState.CURRENT)e.setState(ApplicationEvent.EventState.DONE); });
        ApplicationEvent submitted=milestone(app,ApplicationEvent.CODE_SUBMITTED,"Đã nộp đơn ứng tuyển");
        ApplicationEvent screening=milestone(app,ApplicationEvent.CODE_SCREENING,"Nhà tuyển dụng xem hồ sơ");
        ApplicationEvent interview=milestone(app,ApplicationEvent.CODE_INTERVIEW,"Phỏng vấn");
        ApplicationEvent result=milestone(app,ApplicationEvent.CODE_RESULT,"Kết quả cuối cùng");
        complete(submitted,now);
        switch(next){
            case SCREENING -> current(screening,now,null);
            case INTERVIEW -> { complete(screening,now); current(interview,now,null); }
            case OFFER -> { complete(screening,now); complete(interview,now); current(result,now,"Đề nghị làm việc"); }
            case ACCEPTED -> { complete(result,now); current(result,now,"Ứng viên đã chấp nhận đề nghị làm việc"); }
            case REJECTED -> {
                // Chỉ đánh dấu DONE những bước đơn đã thực sự đi qua.
                if (current.ordinal() >= ApplicationStatus.SCREENING.ordinal()) complete(screening,now);
                if (current.ordinal() >= ApplicationStatus.INTERVIEW.ordinal()) complete(interview,now);
                current(result,now, rejectionReason==null?"Nhà tuyển dụng đã từ chối hồ sơ":rejectionReason);
            }
            case WITHDRAWN -> current(result,now,resultLabel==null?"Ứng viên đã rút đơn":resultLabel);
            case SUBMITTED -> throw new IllegalStateException("Không thể quay về trạng thái Đã nộp.");
        }
        if (next==ApplicationStatus.REJECTED || next==ApplicationStatus.WITHDRAWN) cancelInterview(app, resultLabel==null?"Đơn tuyển dụng đã kết thúc.":resultLabel);
        if (notifyCandidate) notificationService.applicationStatus(app,next,rejectionReason);
        auditLogService.record(actor,"UPDATE_APPLICATION_STATUS","APPLICATION",app.getId(),current.name(),next.name(),resultLabel);
    }

    private void cancelInterview(Application app, String reason) {
        List<Interview> activeRounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app).stream()
                .filter(i -> i.getStatus() == InterviewStatus.SCHEDULED || i.getStatus() == InterviewStatus.CONFIRMED)
                .toList();
        if (activeRounds.isEmpty()) return;
        LocalDateTime now = LocalDateTime.now(clock);
        activeRounds.forEach(interview -> {
            interview.setStatus(InterviewStatus.CANCELLED);
            interview.setResult(reason);
            interview.setUpdatedAt(now);
            User assigned = interview.getInterviewerUser();
            if (assigned != null && assigned.getId() != null) {
                String candidateName = app.getCandidate() == null ? "ứng viên" : app.getCandidate().getFullName();
                String jobTitle = app.getJob() == null ? "" : " — " + app.getJob().getTitle();
                notificationService.notify(assigned, NotificationType.INTERVIEW, "Lịch phỏng vấn đã bị huỷ",
                        "Lịch " + interview.getDisplayTitle() + " với " + candidateName + jobTitle
                                + " đã bị huỷ vì đơn ứng tuyển kết thúc.",
                        "/employer/candidates");
            }
        });
        notificationService.interview(app, "Lịch phỏng vấn đã được huỷ vì đơn ứng tuyển kết thúc: " + reason);
    }
    private Application ownedBy(Long id,User candidate){Application app=load(id); if(candidate==null||!candidate.isCandidate()||app.getCandidate()==null||!candidate.getId().equals(app.getCandidate().getId()))throw new BadRequestException("Bạn không có quyền thao tác đơn này."); return app;}
    private Application load(Long id){
        return applicationRepository.findById(id)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + id));
    }
    private void checkCompany(Application app,Long cid){if(app.getJob()==null||app.getJob().getCompany()==null||cid==null||!cid.equals(app.getJob().getCompany().getId()))throw new BadRequestException("Bạn không có quyền thao tác đơn này.");}
    private void recordStatusHistory(Application app, ApplicationStatus from, ApplicationStatus to, User actor, String note) {
        if (app == null || to == null) return;
        statusHistoryRepository.save(new ApplicationStatusHistory(app, from, to, actor, LocalDateTime.now(clock), note));
    }

    private ApplicationEvent milestone(Application app,String code,String label){for(ApplicationEvent e:app.getEvents())if(code.equals(e.getMilestoneCode()))return e; ApplicationEvent e=new ApplicationEvent(code,label,ApplicationEvent.EventState.NONE,null); app.addEvent(e); return e;}
    private void complete(ApplicationEvent e,LocalDateTime t){e.setState(ApplicationEvent.EventState.DONE);if(e.getEventTime()==null)e.setEventTime(t);}
    private void current(ApplicationEvent e,LocalDateTime t,String note){e.setState(ApplicationEvent.EventState.CURRENT);e.setEventTime(t);if(note!=null)e.setNote(note);}
}
