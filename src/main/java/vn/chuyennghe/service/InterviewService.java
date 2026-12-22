package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.validation.ValidationPolicies;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InterviewService {
    private final Clock clock;
    private final IInterviewRepository interviewRepository;
    private final IApplicationRepository applicationRepository;
    private final IJobRepository jobRepository;
    private final IUserRepository userRepository;
    private final ApplicationService applicationService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final UserService userService;
    private final ICandidateEvaluationRepository candidateEvaluationRepository;

    private static final int DEFAULT_DURATION_MINUTES = 60;
    private static final int MIN_DURATION_MINUTES = 30;
    private static final int MAX_DURATION_MINUTES = 120;
    public static final int REMINDER_HOURS_BEFORE = 24;
    public static final int CANDIDATE_CONFIRMATION_CUTOFF_HOURS = 1;
    public static final int RESCHEDULE_MIN_NOTICE_HOURS = 3;

    public Interview latestFor(Application application) {
        return interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application).orElse(null);
    }

    public java.util.Map<Long, Interview> latestForApplications(java.util.Collection<Long> applicationIds) {
        return latestForApplications(applicationIds, null);
    }

    public java.util.Map<Long, Interview> latestForApplications(java.util.Collection<Long> applicationIds, Long interviewerId) {
        if (applicationIds == null || applicationIds.isEmpty()) return java.util.Map.of();
        java.util.Map<Long, Interview> latest = new java.util.HashMap<>();
        java.util.stream.Stream<Interview> stream = interviewRepository.findForApplicationsLatestFirst(applicationIds).stream();
        if (interviewerId != null) {
            stream = stream.filter(i -> i.getInterviewerUser() != null && interviewerId.equals(i.getInterviewerUser().getId()));
        }
        stream.forEach(i -> latest.putIfAbsent(i.getApplication().getId(), i));
        return latest;
    }

    public java.util.List<Interview> historyFor(Application application) {
        return interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application);
    }

    /**
     * Lịch sử phỏng vấn theo đúng phạm vi của người xem. Interviewer chỉ được
     * nhìn các round được phân công cho chính mình; OWNER/RECRUITER xem toàn bộ
     * lịch sử của application thuộc công ty.
     */
    public java.util.List<Interview> historyFor(Application application, User viewer) {
        if (application == null || application.getJob() == null || application.getJob().getCompany() == null) {
            throw new BadRequestException("Đơn ứng tuyển không hợp lệ.");
        }
        userService.assertCanViewInterviews(viewer);
        validateCompany(application, viewer.getCompany().getId());
        if (viewer.isInterviewer()) {
            return interviewRepository.findByApplicationIdAndInterviewerUserIdOrderByRoundNumberAscScheduledAtAsc(
                    application.getId(), viewer.getId());
        }
        return interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application);
    }

    public record MyInterviews(java.util.List<Interview> upcoming,
                               java.util.List<Interview> pendingEvaluation,
                               java.util.List<Interview> evaluated,
                               java.util.List<Interview> history) { }

    /** Workspace chỉ lấy assignment của chính Interviewer ngay tại DB. */
    public MyInterviews myInterviews(User interviewer) {
        userService.assertCanViewInterviews(interviewer);
        if (!interviewer.isInterviewer()) {
            throw new BadRequestException("Trang Phỏng vấn của tôi chỉ dành cho Interviewer.");
        }
        java.util.List<Interview> assigned = interviewRepository.findWorkspaceByInterviewerUserId(interviewer.getId());
        java.util.List<Long> interviewIds = assigned.stream().map(Interview::getId).filter(Objects::nonNull).toList();
        java.util.Set<Long> evaluatedIds = interviewIds.isEmpty() ? java.util.Set.of()
                : new java.util.HashSet<>(candidateEvaluationRepository.findEvaluatedInterviewIds(interviewer.getId(), interviewIds));
        LocalDateTime now = LocalDateTime.now(clock);

        java.util.List<Interview> upcoming = assigned.stream()
                .filter(i -> (i.getStatus() == InterviewStatus.SCHEDULED || i.getStatus() == InterviewStatus.CONFIRMED)
                        && !i.getScheduledAt().isBefore(now))
                .toList();
        java.util.List<Interview> pending = assigned.stream()
                .filter(i -> i.getStatus() == InterviewStatus.COMPLETED && !evaluatedIds.contains(i.getId()))
                .toList();
        java.util.List<Interview> evaluated = assigned.stream()
                .filter(i -> i.getStatus() == InterviewStatus.COMPLETED && evaluatedIds.contains(i.getId()))
                .toList();
        java.util.Set<Long> primaryIds = java.util.stream.Stream.of(upcoming, pending, evaluated)
                .flatMap(java.util.Collection::stream).map(Interview::getId).collect(java.util.stream.Collectors.toSet());
        java.util.List<Interview> history = assigned.stream()
                .filter(i -> !primaryIds.contains(i.getId()))
                .sorted(java.util.Comparator.comparing(Interview::getScheduledAt).reversed())
                .toList();
        return new MyInterviews(upcoming, pending, evaluated, history);
    }

    public Interview findForEmployer(Long id, User employer) {
        userService.assertCanManageInterviews(employer);
        Interview i = find(id);
        validateCompany(i.getApplication(), employer.getCompany().getId());
        return i;
    }

    public static boolean isReopenable(InterviewStatus status) {
        return status == InterviewStatus.DECLINED || status == InterviewStatus.CANCELLED
                || status == InterviewStatus.NO_SHOW || status == InterviewStatus.COMPLETED;
    }

    @Transactional
    public Interview schedule(Long applicationId, User employer, LocalDateTime scheduledAt, String roundTitle,
                              String location, String meetingUrl, String interviewer, String note) {
        return scheduleInternal(applicationId, employer, scheduledAt, DEFAULT_DURATION_MINUTES, roundTitle, location,
                meetingUrl, interviewer, null, note, null);
    }

    @Transactional
    public Interview schedule(Long applicationId, User employer, LocalDateTime scheduledAt, String roundTitle,
                              String location, String meetingUrl, Long interviewerUserId, String note) {
        return schedule(applicationId, employer, scheduledAt, DEFAULT_DURATION_MINUTES, roundTitle, location,
                meetingUrl, interviewerUserId, note);
    }

    @Transactional
    public Interview schedule(Long applicationId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle,
                              String location, String meetingUrl, Long interviewerUserId, String note) {
        return scheduleInternal(applicationId, employer, scheduledAt, durationMinutes, roundTitle, location,
                meetingUrl, null, interviewerUserId, note, null);
    }

    /**
     * Tạo vòng phỏng vấn theo lock order thống nhất:
     * Candidate -> Job -> Application -> Interviewer -> Interview.
     * Candidate lock giúp serialize lịch của cùng một ứng viên giữa nhiều Job; Job/Application
     * lock giúp hai recruiter không cùng tạo một round; Interviewer lock giúp kiểm tra conflict
     * atomically với các request dùng cùng interviewer.
     */
    private Interview scheduleInternal(Long applicationId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle,
                                       String location, String meetingUrl, String interviewer, Long interviewerUserId, String note, Long excludeInterviewId) {
        userService.assertCanManageInterviews(employer);

        // Đọc nhẹ để xác định resource cần khóa, sau đó khóa theo thứ tự chuẩn.
        Application snapshot = loadApplication(applicationId);
        validateCompany(snapshot, employer.getCompany().getId());
        User lockedCandidate = lockUserForInterview(snapshot.getCandidate());
        Job lockedJob = lockJobForApplication(snapshot);
        Application app = applicationRepository.findByIdForUpdate(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + applicationId));
        validateCompany(app, employer.getCompany().getId());

        User interviewerUser = null;
        if (interviewerUserId != null) {
            // requireActiveInterviewer() tự khóa row interviewer; gọi sau Job/Application để tránh
            // lock order đảo ngược với các flow recruitment khác.
            interviewerUser = userService.requireActiveInterviewer(employer, interviewerUserId);
            interviewer = interviewerUser.getFullName();
        }

        Interview existing = latestFor(app);
        if (existing != null && (existing.getRescheduleRequestedAt() != null || existing.getRequestedScheduledAt() != null)) {
            throw new BadRequestException("Vòng phỏng vấn hiện tại đang có yêu cầu đổi lịch chờ xử lý.");
        }
        boolean firstRound = app.getStatus() == ApplicationStatus.SCREENING && existing == null;
        boolean nextRound = app.getStatus() == ApplicationStatus.INTERVIEW
                && (existing == null || isReopenable(existing.getStatus()));
        if (!firstRound && !nextRound) {
            if (app.getStatus() == ApplicationStatus.INTERVIEW) {
                throw new BadRequestException("Đơn này đang có một lịch phỏng vấn đang chờ. Hãy xử lý vòng hiện tại trước khi tạo vòng mới.");
            }
            throw new BadRequestException("Chỉ có thể lên lịch vòng phỏng vấn đầu tiên khi đơn đang ở bước Xem hồ sơ.");
        }
        validateForSchedule(scheduledAt, durationMinutes, location, meetingUrl, interviewer, note);
        int roundNumber = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app).stream()
                .mapToInt(Interview::getRoundNumber).max().orElse(0) + 1;
        ensureNoInterviewerConflict(interviewerUser, scheduledAt, durationMinutes, excludeInterviewId);
        ensureNoCandidateConflict(lockedCandidate, scheduledAt, durationMinutes, excludeInterviewId);

        Interview i = new Interview();
        i.setApplication(app);
        i.setRoundNumber(roundNumber);
        i.setRoundTitle(normalizeRoundTitle(roundTitle, roundNumber));
        i.setScheduledAt(scheduledAt);
        i.setDurationMinutes(normalizeDuration(durationMinutes));
        i.setLocation(blankToNull(location));
        i.setMeetingUrl(blankToNull(meetingUrl));
        i.setInterviewer(blankToNull(interviewer));
        i.setInterviewerUser(interviewerUser);
        i.setNote(blankToNull(note));
        i.setStatus(InterviewStatus.SCHEDULED);
        i.setCreatedAt(LocalDateTime.now(clock));
        i.setUpdatedAt(LocalDateTime.now(clock));
        i = interviewRepository.save(i);
        if (firstRound) applicationService.markInterviewScheduled(applicationId, employer);
        notificationService.interview(app, i, firstRound
                ? "Nhà tuyển dụng đã lên lịch vòng phỏng vấn đầu tiên. Bạn có thể xác nhận hoặc yêu cầu đổi lịch."
                : "Nhà tuyển dụng đã lên lịch một vòng phỏng vấn mới. Bạn có thể xác nhận hoặc yêu cầu đổi lịch.");
        auditLogService.record(employer, firstRound ? "SCHEDULE_INTERVIEW" : "SCHEDULE_INTERVIEW_ROUND", "INTERVIEW", i.getId(),
                firstRound ? ApplicationStatus.SCREENING.name() : "ROUND_" + (roundNumber - 1),
                "ROUND_" + roundNumber, i.getDisplayTitle() + " · " + i.getScheduledText());
        return i;
    }

    @Transactional
    public Interview update(Long interviewId, User employer, LocalDateTime scheduledAt, String roundTitle, String location,
                            String meetingUrl, String interviewer, String note, InterviewStatus status, String result) {
        return updateInternal(interviewId, employer, scheduledAt, DEFAULT_DURATION_MINUTES, roundTitle, location, meetingUrl,
                interviewer, null, null, note, status, result, null);
    }

    @Transactional
    public Interview update(Long interviewId, User employer, LocalDateTime scheduledAt, String roundTitle, String location,
                            String meetingUrl, Long interviewerUserId, String note, InterviewStatus status, String result) {
        return update(interviewId, employer, scheduledAt, DEFAULT_DURATION_MINUTES, roundTitle, location, meetingUrl, interviewerUserId, note, status, result, null);
    }

    @Transactional
    public Interview update(Long interviewId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle, String location,
                            String meetingUrl, Long interviewerUserId, String note, InterviewStatus status, String result) {
        return update(interviewId, employer, scheduledAt, durationMinutes, roundTitle, location, meetingUrl, interviewerUserId, note, status, result, null);
    }

    @Transactional
    public Interview update(Long interviewId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle, String location,
                            String meetingUrl, Long interviewerUserId, String note, InterviewStatus status, String result, Long expectedVersion) {
        return updateInternal(interviewId, employer, scheduledAt, durationMinutes, roundTitle, location, meetingUrl,
                null, interviewerUserId, null, note, status, result, expectedVersion);
    }

    private Interview updateInternal(Long interviewId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle, String location,
                                     String meetingUrl, String interviewer, Long interviewerUserId, User interviewerUser, String note, InterviewStatus status, String result) {
        return updateInternal(interviewId, employer, scheduledAt, durationMinutes, roundTitle, location, meetingUrl,
                interviewer, interviewerUserId, interviewerUser, note, status, result, null);
    }

    private Interview updateInternal(Long interviewId, User employer, LocalDateTime scheduledAt, int durationMinutes, String roundTitle, String location,
                                     String meetingUrl, String interviewer, Long interviewerUserId, User interviewerUser, String note, InterviewStatus status, String result, Long expectedVersion) {
        userService.assertCanManageInterviews(employer);
        Interview snapshot = findForEmployer(interviewId, employer);
        Application snapshotApp = snapshot.getApplication();
        User lockedCandidate = lockUserForInterview(snapshotApp.getCandidate());
        Job lockedJob = lockJobForApplication(snapshotApp);
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshotApp.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshotApp.getId()));
        validateCompany(lockedApp, employer.getCompany().getId());
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        User requestedInterviewer = lockInterviewersForUpdate(employer, snapshotInterviewerId, interviewerUserId);
        Interview i = interviewRepository.findByIdForUpdate(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + interviewId));
        assertInterviewerUnchanged(snapshotInterviewerId, i);
        if (expectedVersion == null || expectedVersion.longValue() != i.getVersion()) {
            throw new ConflictException("Lịch phỏng vấn đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
        if (i.getApplication().getStatus().isTerminal()) throw new BadRequestException("Đơn ứng tuyển đã kết thúc nên không thể chỉnh sửa lịch phỏng vấn.");

        if (interviewerUserId != null) {
            interviewerUser = requestedInterviewer;
            interviewer = interviewerUser.getFullName();
        }
        InterviewStatus requested = status == null ? i.getStatus() : status;
        validateForUpdate(scheduledAt, durationMinutes, location, meetingUrl, interviewer, note, i.getStatus(), requested, result);
        if (requested == InterviewStatus.SCHEDULED || requested == InterviewStatus.CONFIRMED) {
            ensureNoInterviewerConflict(interviewerUser, scheduledAt, durationMinutes, i.getId());
            ensureNoCandidateConflict(lockedCandidate, scheduledAt, durationMinutes, i.getId());
        }
        InterviewStatus old = i.getStatus();
        LocalDateTime oldScheduledAt = i.getScheduledAt();
        int oldDurationMinutes = normalizeDuration(i.getDurationMinutes());
        String oldLocation = blankToNull(i.getLocation());
        String oldMeetingUrl = blankToNull(i.getMeetingUrl());
        Long oldInterviewerId = i.getInterviewerUser() == null ? null : i.getInterviewerUser().getId();

        int newDurationMinutes = normalizeDuration(durationMinutes);
        String newLocation = blankToNull(location);
        String newMeetingUrl = blankToNull(meetingUrl);
        Long newInterviewerId = interviewerUser == null ? null : interviewerUser.getId();
        boolean scheduledTimeChanged = !Objects.equals(oldScheduledAt, scheduledAt);
        boolean scheduleChanged = scheduledTimeChanged
                || oldDurationMinutes != newDurationMinutes
                || !Objects.equals(oldLocation, newLocation)
                || !Objects.equals(oldMeetingUrl, newMeetingUrl)
                || !Objects.equals(oldInterviewerId, newInterviewerId);

        // Khi nhà tuyển dụng thay đổi bất kỳ thông tin nào ảnh hưởng trực tiếp đến
        // lịch mà ứng viên đã xác nhận, xác nhận cũ không còn hợp lệ.
        // Lịch phải quay về SCHEDULED để ứng viên xác nhận lại thời gian mới.
        InterviewStatus effectiveStatus = requested;
        if (old == InterviewStatus.CONFIRMED && requested == InterviewStatus.SCHEDULED && !scheduleChanged) {
            throw new FieldValidationException("status", "Không thể chuyển lịch đã được ứng viên xác nhận về Chờ xác nhận nếu lịch không thay đổi.");
        }
        boolean resetCandidateConfirmation = scheduleChanged
                && old == InterviewStatus.CONFIRMED
                && (requested == InterviewStatus.CONFIRMED || requested == InterviewStatus.SCHEDULED);
        if (resetCandidateConfirmation) {
            effectiveStatus = InterviewStatus.SCHEDULED;
        }

        // Khi người của công ty chủ động đổi giờ bắt đầu, giờ mới cũng phải
        // cách thời điểm hiện tại ít nhất 3 giờ. Thay đổi tên/ghi chú hoặc
        // chỉnh thông tin khác mà không đổi giờ không bị chặn bởi rule này.
        if (scheduledTimeChanged
                && (effectiveStatus == InterviewStatus.SCHEDULED || effectiveStatus == InterviewStatus.CONFIRMED || effectiveStatus == InterviewStatus.DECLINED)) {
            LocalDateTime now = LocalDateTime.now(clock);
            LocalDateTime minimumNotice = now.plusHours(RESCHEDULE_MIN_NOTICE_HOURS);
            if (scheduledAt == null || !scheduledAt.isAfter(now)) {
                throw new FieldValidationException("scheduledAt", "Thời gian phỏng vấn phải ở tương lai.");
            }
            if (scheduledAt.isBefore(minimumNotice)) {
                throw new FieldValidationException("scheduledAt", "Thời gian phỏng vấn mới phải cách thời điểm hiện tại ít nhất "
                        + RESCHEDULE_MIN_NOTICE_HOURS + " giờ.");
            }
        }

        i.setScheduledAt(scheduledAt);
        i.setDurationMinutes(newDurationMinutes);
        i.setRoundTitle(normalizeRoundTitle(roundTitle, i.getRoundNumber()));
        i.setLocation(newLocation);
        i.setMeetingUrl(newMeetingUrl);
        i.setInterviewer(blankToNull(interviewer));
        i.setInterviewerUser(interviewerUser);
        i.setNote(blankToNull(note));
        i.setStatus(effectiveStatus);
        i.setResult(blankToNull(result));

        if (scheduleChanged || (effectiveStatus == InterviewStatus.SCHEDULED || effectiveStatus == InterviewStatus.CONFIRMED)
                && (old == InterviewStatus.DECLINED || old == InterviewStatus.CANCELLED || old == InterviewStatus.NO_SHOW)) {
            i.setReminderSentAt(null);
        }
        i.setUpdatedAt(LocalDateTime.now(clock));

        // Chỉ reset xác nhận của ứng viên khi thay đổi thực sự ảnh hưởng đến lịch.
        // Thay đổi nội dung mô tả như tên vòng hoặc ghi chú vẫn phải thông báo cho ứng viên
        // nhưng không được biến một lịch CONFIRMED thành "đã chờ xác nhận" một cách âm thầm.
        if (resetCandidateConfirmation) {
            i.setCandidateRespondedAt(null);
            i.setCandidateResponseType(null);
            i.setCandidateResponseNote(null);
        }
        clearRescheduleRequest(i);

        String candidateMessage = resetCandidateConfirmation
                ? "Nhà tuyển dụng đã thay đổi lịch " + i.getDisplayTitle()
                    + ". Thời gian mới: " + i.getScheduledText() + ". Vui lòng xác nhận lại lịch phỏng vấn."
                : "Lịch " + i.getDisplayTitle() + " đã được cập nhật. Trạng thái hiện tại: " + i.getStatus().getLabel() + ".";
        notificationService.interview(i.getApplication(), i, candidateMessage);
        auditLogService.record(employer, "UPDATE_INTERVIEW", "INTERVIEW", i.getId(), old.name(), i.getStatus().name(),
                scheduleChanged ? "LỊCH ĐÃ THAY ĐỔI · " + i.getScheduledText() : i.getResult());
        return i;
    }

    public Interview findForCandidate(Long interviewId, User candidate) {
        Interview i = find(interviewId);
        if (candidate == null || !candidate.isCandidate() || i.getApplication().getCandidate() == null
                || !candidate.getId().equals(i.getApplication().getCandidate().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác lịch phỏng vấn này.");
        }
        return i;
    }

    /**
     * Candidate response lock order: Candidate -> Job -> Application -> Interviewer -> Interview.
     * Scheduler dùng cùng thứ tự trước khi khóa Interview để tránh race với reminder.
     */
    @Transactional
    public void confirmByCandidate(Long id, User candidate) {
        Interview snapshot = findForCandidate(id, candidate);
        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        User lockedInterviewer = lockAssignedInterviewer(snapshot);
        Interview i = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        validateCandidateOwnership(i, lockedCandidate);
        assertLatestActionable(i, lockedApp);
        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW || i.getStatus() != InterviewStatus.SCHEDULED) {
            throw new BadRequestException("Lịch này không còn ở trạng thái có thể xác nhận.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (i.getScheduledAt() == null || !i.getScheduledAt().isAfter(now)) {
            throw new BadRequestException("Lịch phỏng vấn đã đến thời điểm diễn ra và không còn có thể xác nhận.");
        }
        LocalDateTime confirmationDeadline = i.getScheduledAt().minusHours(CANDIDATE_CONFIRMATION_CUTOFF_HOURS);
        if (!now.isBefore(confirmationDeadline)) {
            throw new BadRequestException("Đã quá hạn xác nhận lịch phỏng vấn. Thời hạn xác nhận là trước giờ bắt đầu 1 giờ. Bạn vẫn có thể yêu cầu đổi lịch hoặc từ chối lịch trước giờ bắt đầu.");
        }
        // Giữ biến lock rõ ràng để thể hiện interviewer đã được khóa trước Interview.
        if (lockedJob == null || (i.getInterviewerUser() != null && lockedInterviewer == null)) {
            throw new ResourceNotFoundException("Thông tin phỏng vấn không còn hợp lệ.");
        }
        i.setStatus(InterviewStatus.CONFIRMED);
        i.setCandidateRespondedAt(LocalDateTime.now(clock));
        i.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        i.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");
        i.setUpdatedAt(LocalDateTime.now(clock));
        notifyEmployer(i, lockedCandidate.getFullName() + " đã xác nhận " + i.getDisplayTitle() + " lúc " + i.getScheduledText() + ".");
    }

    @Transactional
    public void declineByCandidate(Long id, User candidate, String reason) {
        Interview snapshot = findForCandidate(id, candidate);
        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        User lockedInterviewer = lockAssignedInterviewer(snapshot);
        Interview i = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        validateCandidateOwnership(i, lockedCandidate);
        assertLatestActionable(i, lockedApp);
        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW
                || (i.getStatus() != InterviewStatus.SCHEDULED && i.getStatus() != InterviewStatus.CONFIRMED)) {
            throw new BadRequestException("Lịch này không còn ở trạng thái có thể từ chối.");
        }
        if (i.getScheduledAt() == null || !i.getScheduledAt().isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Lịch phỏng vấn đã bắt đầu hoặc đã qua, không còn có thể từ chối trực tiếp.");
        }
        String r = normalizeReasonField(reason, "Vui lòng cho biết lý do không thể tham dự.");
        if (r.length() > 1000) throw new FieldValidationException("reason", "Lý do không được vượt quá 1000 ký tự.");
        if (lockedJob == null || (i.getInterviewerUser() != null && lockedInterviewer == null)) {
            throw new ResourceNotFoundException("Thông tin phỏng vấn không còn hợp lệ.");
        }
        i.setStatus(InterviewStatus.DECLINED);
        i.setCandidateRespondedAt(LocalDateTime.now(clock));
        i.setCandidateResponseType(CandidateInterviewResponse.DECLINED);
        i.setCandidateResponseNote(r);
        i.setUpdatedAt(LocalDateTime.now(clock));
        notifyEmployer(i, lockedCandidate.getFullName() + " không thể tham dự " + i.getDisplayTitle() + " lúc " + i.getScheduledText() + ". Lý do: " + r);
    }

    @Transactional
    public void requestReschedule(Long id, User candidate, LocalDateTime requestedAt, String reason) {
        Interview snapshot = findForCandidate(id, candidate);
        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        User interviewerUser = lockAssignedInterviewer(snapshot);
        Interview i = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        assertInterviewerUnchanged(snapshotInterviewerId, i);
        validateCandidateOwnership(i, lockedCandidate);
        assertLatestActionable(i, lockedApp);
        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW
                || !(i.getStatus() == InterviewStatus.SCHEDULED
                    || i.getStatus() == InterviewStatus.CONFIRMED
                    || i.getStatus() == InterviewStatus.DECLINED)) {
            throw new BadRequestException("Lịch này không còn có thể yêu cầu đổi lịch.");
        }
        if (i.getRescheduleRequestedAt() != null || i.getRequestedScheduledAt() != null) {
            throw new BadRequestException("Bạn đã có một yêu cầu đổi lịch đang chờ nhà tuyển dụng xử lý.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (i.getScheduledAt() == null || !i.getScheduledAt().isAfter(now)) {
            throw new BadRequestException("Lịch phỏng vấn đã bắt đầu hoặc đã qua, không còn có thể yêu cầu đổi lịch.");
        }
        if (i.getInterviewerUser() != null && interviewerUser == null) {
            throw new BadRequestException("Người phỏng vấn hiện không còn tồn tại. Vui lòng liên hệ nhà tuyển dụng.");
        }
        try {
            validateForSchedule(requestedAt, i.getDurationMinutes(), i.getLocation(), i.getMeetingUrl(), i.getInterviewer(), i.getNote());
        } catch (FieldValidationException ex) {
            if ("scheduledAt".equals(ex.getField())) {
                throw new FieldValidationException("requestedAt", ex.getMessage());
            }
            throw ex;
        }
        LocalDateTime minimumRequestedAt = now.plusHours(RESCHEDULE_MIN_NOTICE_HOURS);
        if (requestedAt.isBefore(minimumRequestedAt)) {
            throw new FieldValidationException("requestedAt", "Thời gian đề xuất phải cách thời điểm hiện tại ít nhất "
                    + RESCHEDULE_MIN_NOTICE_HOURS + " giờ để nhà tuyển dụng và người phỏng vấn có đủ thời gian xác nhận, chuẩn bị lịch mới.");
        }
        String r = normalizeReason(reason, "Vui lòng cho biết lý do đổi lịch.");
        if (r.length() > 1000) throw new BadRequestException("Lý do không được vượt quá 1000 ký tự.");
        try {
            ensureNoInterviewerConflict(interviewerUser, requestedAt, i.getDurationMinutes(), i.getId());
            ensureNoCandidateConflict(lockedCandidate, requestedAt, i.getDurationMinutes(), i.getId());
        } catch (FieldValidationException ex) {
            if ("scheduledAt".equals(ex.getField())) {
                throw new FieldValidationException("requestedAt", ex.getMessage());
            }
            throw ex;
        }
        i.setRescheduleRequestedAt(LocalDateTime.now(clock)); i.setRequestedScheduledAt(requestedAt); i.setRescheduleReason(r); i.setUpdatedAt(LocalDateTime.now(clock));
        User recipient = userService.recruitmentNotificationRecipient(lockedJob.getCompany(), lockedJob.getCreatedBy());
        if (recipient != null) notificationService.notify(recipient, NotificationType.INTERVIEW, "Ứng viên yêu cầu đổi lịch",
                candidate.getFullName() + " muốn đổi " + i.getDisplayTitle() + " từ " + i.getScheduledText() + " sang " + DateUtilsText(requestedAt) + ". Lý do: " + r,
                "/employer/interviews/" + i.getId() + "/edit");
    }

    private void clearRescheduleRequest(Interview i) { i.setRescheduleRequestedAt(null); i.setRequestedScheduledAt(null); i.setRescheduleReason(null); }

    @Transactional
    public void acceptRescheduleRequest(Long id, User employer, Long expectedVersion) {
        Interview snapshot = findForEmployer(id, employer);
        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        User interviewerUser = snapshotInterviewerId == null ? null
                : userService.requireActiveInterviewer(employer, snapshotInterviewerId);
        Interview i = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        assertInterviewerUnchanged(snapshotInterviewerId, i);
        assertExpectedVersion(i, expectedVersion);
        validateCompany(lockedApp, employer.getCompany().getId());
        assertLatestActionable(i, lockedApp);
        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW) throw new BadRequestException("Đơn không còn ở bước Phỏng vấn.");
        if (i.getRescheduleRequestedAt() == null || i.getRequestedScheduledAt() == null) throw new BadRequestException("Không có yêu cầu đổi lịch nào đang chờ.");
        LocalDateTime minimumAcceptedAt = LocalDateTime.now(clock).plusHours(RESCHEDULE_MIN_NOTICE_HOURS);
        if (i.getRequestedScheduledAt().isBefore(minimumAcceptedAt)) {
            throw new BadRequestException("Thời gian ứng viên đề xuất phải cách thời điểm chấp thuận ít nhất "
                    + RESCHEDULE_MIN_NOTICE_HOURS + " giờ.");
        }
        ensureNoInterviewerConflict(interviewerUser, i.getRequestedScheduledAt(), i.getDurationMinutes(), i.getId());
        ensureNoCandidateConflict(lockedCandidate, i.getRequestedScheduledAt(), i.getDurationMinutes(), i.getId());
        i.setScheduledAt(i.getRequestedScheduledAt()); i.setStatus(InterviewStatus.SCHEDULED); i.setCandidateRespondedAt(null); i.setCandidateResponseType(null); i.setCandidateResponseNote(null); clearRescheduleRequest(i); i.setReminderSentAt(null); i.setUpdatedAt(LocalDateTime.now(clock));
        notificationService.interview(i.getApplication(), i, "Nhà tuyển dụng đã đồng ý đổi lịch " + i.getDisplayTitle() + ". Vui lòng xác nhận lại lịch mới.");
        auditLogService.record(employer, "ACCEPT_RESCHEDULE", "INTERVIEW", i.getId(), null, InterviewStatus.SCHEDULED.name(), i.getScheduledText());
    }

    @Transactional
    public void rejectRescheduleRequest(Long id, User employer, String reason, Long expectedVersion) {
        Interview snapshot = findForEmployer(id, employer);
        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        lockAssignedInterviewer(snapshot);
        Interview i = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        assertInterviewerUnchanged(snapshotInterviewerId, i);
        assertExpectedVersion(i, expectedVersion);
        validateCompany(lockedApp, employer.getCompany().getId());
        assertLatestActionable(i, lockedApp);
        if (i.getRescheduleRequestedAt() == null) throw new BadRequestException("Không có yêu cầu đổi lịch nào đang chờ.");
        String r = reason == null || reason.isBlank() ? "Nhà tuyển dụng giữ nguyên lịch ban đầu." : reason.trim();
        if (r.length() > 500) throw new BadRequestException("Lý do không được vượt quá 500 ký tự.");
        clearRescheduleRequest(i); i.setUpdatedAt(LocalDateTime.now(clock));
        notificationService.interview(i.getApplication(), i, "Nhà tuyển dụng giữ nguyên lịch " + i.getDisplayTitle() + ". Lý do: " + r);
        auditLogService.record(employer, "REJECT_RESCHEDULE", "INTERVIEW", i.getId(), null, i.getStatus().name(), r);
    }

    /** Ghi nhận vắng mặt thủ công; tuyệt đối không suy diễn từ việc lịch đã qua giờ. */
    @Transactional
    public void markNoShow(Long id, User actor, String reason, Long expectedVersion) {
        userService.assertCanViewInterviews(actor);
        Interview snapshot = find(id);
        validateCompany(snapshot.getApplication(), actor.getCompany().getId());
        if (actor.isInterviewer() && (snapshot.getInterviewerUser() == null
                || !actor.getId().equals(snapshot.getInterviewerUser().getId()))) {
            throw new BadRequestException("Bạn chỉ được cập nhật lịch phỏng vấn được phân công cho mình.");
        }

        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        lockAssignedInterviewer(snapshot);
        Interview interview = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        assertInterviewerUnchanged(snapshotInterviewerId, interview);
        assertExpectedVersion(interview, expectedVersion);
        validateCompany(lockedApp, actor.getCompany().getId());
        assertLatestActionable(interview, lockedApp);
        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW
                || (interview.getStatus() != InterviewStatus.SCHEDULED && interview.getStatus() != InterviewStatus.CONFIRMED)) {
            throw new BadRequestException("Lịch này không còn ở trạng thái có thể ghi nhận vắng mặt.");
        }
        if (interview.getScheduledAt() == null || interview.getScheduledAt().isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Chỉ có thể ghi nhận vắng mặt sau thời điểm phỏng vấn.");
        }
        String normalizedReason = normalizeReason(reason, "Vui lòng nhập lý do ghi nhận ứng viên không tham dự.");
        if (normalizedReason.length() > 1000) {
            throw new FieldValidationException("reason", "Lý do không được vượt quá 1000 ký tự.");
        }
        if (lockedCandidate == null || lockedJob == null) {
            throw new ResourceNotFoundException("Thông tin phỏng vấn không còn hợp lệ.");
        }
        InterviewStatus old = interview.getStatus();
        interview.setStatus(InterviewStatus.NO_SHOW);
        interview.setResult(normalizedReason);
        clearRescheduleRequest(interview);
        interview.setUpdatedAt(LocalDateTime.now(clock));
        notificationService.interview(interview.getApplication(), interview,
                "Nhà tuyển dụng đã ghi nhận bạn không tham dự " + interview.getDisplayTitle() + ". Lý do: " + normalizedReason);
        auditLogService.record(actor, "MARK_INTERVIEW_NO_SHOW", "INTERVIEW", interview.getId(),
                old.name(), InterviewStatus.NO_SHOW.name(), normalizedReason);
    }

    /** OWNER/RECRUITER hoặc Interviewer được phân công được xác nhận vòng phỏng vấn đã hoàn thành. */
    @Transactional
    public Interview markCompleted(Long id, User actor, String result, Long expectedVersion) {
        userService.assertCanViewInterviews(actor);

        Interview snapshot = find(id);
        validateCompany(snapshot.getApplication(), actor.getCompany().getId());
        if (actor.isInterviewer() && (snapshot.getInterviewerUser() == null
                || !actor.getId().equals(snapshot.getInterviewerUser().getId()))) {
            throw new BadRequestException("Bạn chỉ được xác nhận hoàn thành lịch phỏng vấn được phân công cho mình.");
        }

        User lockedCandidate = lockUserForInterview(snapshot.getApplication().getCandidate());
        Job lockedJob = lockJobForApplication(snapshot.getApplication());
        Application lockedApp = applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + snapshot.getApplication().getId()));
        Long snapshotInterviewerId = interviewerIdOf(snapshot);
        lockAssignedInterviewer(snapshot);
        Interview interview = interviewRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id));
        assertInterviewerUnchanged(snapshotInterviewerId, interview);
        assertExpectedVersion(interview, expectedVersion);
        validateCompany(lockedApp, actor.getCompany().getId());
        assertLatestActionable(interview, lockedApp);

        if (lockedApp.getStatus() != ApplicationStatus.INTERVIEW
                || (interview.getStatus() != InterviewStatus.SCHEDULED
                    && interview.getStatus() != InterviewStatus.CONFIRMED)) {
            throw new BadRequestException("Lịch này không còn ở trạng thái có thể xác nhận hoàn thành.");
        }
        if (interview.getScheduledAt() == null || interview.getScheduledAt().isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Chỉ có thể xác nhận hoàn thành sau thời điểm phỏng vấn.");
        }
        String normalizedResult = normalizeReason(result, "Vui lòng nhập kết quả phỏng vấn.");
        if (normalizedResult.length() > 1000) {
            throw new FieldValidationException("result", "Kết quả phỏng vấn không được vượt quá 1000 ký tự.");
        }
        if (lockedCandidate == null || lockedJob == null) {
            throw new ResourceNotFoundException("Thông tin phỏng vấn không còn hợp lệ.");
        }

        InterviewStatus old = interview.getStatus();
        interview.setStatus(InterviewStatus.COMPLETED);
        interview.setResult(normalizedResult);
        clearRescheduleRequest(interview);
        interview.setUpdatedAt(LocalDateTime.now(clock));
        notificationService.interview(interview.getApplication(), interview,
                "Phía công ty đã xác nhận hoàn thành " + interview.getDisplayTitle()
                        + ". Kết quả: " + normalizedResult);
        auditLogService.record(actor, "COMPLETE_INTERVIEW", "INTERVIEW", interview.getId(),
                old.name(), InterviewStatus.COMPLETED.name(), normalizedResult);
        return interview;
    }

    /**
     * Xử lý các tác vụ tự động cho một interview trong transaction riêng.
     * Lock theo row giúp nhiều scheduler instance không cùng xử lý một lịch.
     *
     * Quy tắc:
     * - Nhắc lịch một lần khi còn tối đa 24 giờ và interview vẫn SCHEDULED/CONFIRMED.
     * - Không tự kết luận NO_SHOW; trạng thái này chỉ được người có quyền ghi nhận thủ công.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public boolean processLifecycle(Long interviewId, LocalDateTime now) {
        Interview snapshot = interviewRepository.findById(interviewId).orElse(null);
        if (snapshot == null || snapshot.getApplication() == null) return false;
        User candidate = snapshot.getApplication().getCandidate();
        if (candidate == null) return false;
        // Match interactive response lock order: Candidate -> Job -> Application -> Interviewer -> Interview.
        lockUserForInterview(candidate);
        lockJobForApplication(snapshot.getApplication());
        applicationRepository.findByIdForUpdate(snapshot.getApplication().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Đơn ứng tuyển không còn tồn tại."));
        lockAssignedInterviewer(snapshot);
        Interview i = interviewRepository.findByIdForUpdate(interviewId).orElse(null);
        if (i == null || i.getApplication() == null) return false;
        if (i.getStatus() != InterviewStatus.SCHEDULED && i.getStatus() != InterviewStatus.CONFIRMED) return false;
        if (now == null) now = LocalDateTime.now(clock);

        if (i.getRescheduleRequestedAt() != null || i.getRequestedScheduledAt() != null) return false;

        LocalDateTime startsAt = i.getScheduledAt();
        if (startsAt == null) return false;

        LocalDateTime endsAt = startsAt.plusMinutes(normalizeDuration(i.getDurationMinutes()));
        if (!now.isBefore(endsAt)) return false;

        LocalDateTime reminderCutoff = now.plusHours(REMINDER_HOURS_BEFORE);
        if (i.getReminderSentAt() == null && !startsAt.isAfter(reminderCutoff) && !startsAt.isBefore(now)) {
            i.setReminderSentAt(now);
            i.setUpdatedAt(now);
            notificationService.interview(i.getApplication(), i,
                    "Nhắc lịch: cuộc phỏng vấn của bạn sẽ diễn ra trong vòng " + REMINDER_HOURS_BEFORE + " giờ.");
            User assigned = i.getInterviewerUser();
            if (assigned != null) {
                notificationService.notify(assigned, NotificationType.INTERVIEW, "Nhắc lịch phỏng vấn",
                        "Lịch " + i.getDisplayTitle() + " sẽ diễn ra lúc " + DateUtilsText(startsAt) + ".",
                        "/employer/interviews/" + i.getId() + "/edit");
            }
            return true;
        }
        return false;
    }

    private void notifyEmployerForLifecycle(Interview i, String message) {
        Application app = i.getApplication();
        if (app == null || app.getJob() == null || app.getJob().getCompany() == null) return;
        User recipient = userService.recruitmentNotificationRecipient(app.getJob().getCompany(), app.getJob().getCreatedBy());
        if (recipient != null) {
            notificationService.notify(recipient, NotificationType.INTERVIEW, "Cập nhật tự động về phỏng vấn", message,
                    "/employer/interviews/" + i.getId() + "/edit");
        }
    }

    private User lockUserForInterview(User candidate) {
        if (candidate == null || candidate.getId() == null) {
            throw new BadRequestException("Ứng viên của lịch phỏng vấn không hợp lệ.");
        }
        return userRepository.findByIdForUpdate(candidate.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Tài khoản ứng viên không còn tồn tại."));
    }

    private User lockAssignedInterviewer(Interview interview) {
        if (interview == null || interview.getInterviewerUser() == null || interview.getInterviewerUser().getId() == null) return null;
        return userRepository.findByIdForUpdate(interview.getInterviewerUser().getId()).orElse(null);
    }

    private User lockInterviewersForUpdate(User employer, Long currentInterviewerId, Long requestedInterviewerId) {
        java.util.List<Long> ids = java.util.stream.Stream.of(currentInterviewerId, requestedInterviewerId)
                .filter(Objects::nonNull).distinct().sorted().toList();
        User requested = null;
        for (Long id : ids) {
            if (id.equals(requestedInterviewerId)) {
                requested = userService.requireActiveInterviewer(employer, id);
            } else {
                userRepository.findByIdForUpdate(id)
                        .orElseThrow(() -> new ResourceNotFoundException("Người phỏng vấn hiện không còn tồn tại."));
            }
        }
        return requested;
    }

    private Long interviewerIdOf(Interview interview) {
        return interview == null || interview.getInterviewerUser() == null ? null : interview.getInterviewerUser().getId();
    }

    private void assertInterviewerUnchanged(Long snapshotInterviewerId, Interview lockedInterview) {
        if (!Objects.equals(snapshotInterviewerId, interviewerIdOf(lockedInterview))) {
            throw new ConflictException("Người phỏng vấn đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
    }

    private void assertExpectedVersion(Interview interview, Long expectedVersion) {
        if (expectedVersion == null || expectedVersion.longValue() != interview.getVersion()) {
            throw new ConflictException("Lịch phỏng vấn đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
    }

    private void assertLatestActionable(Interview interview, Application application) {
        Interview latestActionable = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)
                .stream()
                .filter(candidate -> candidate.getStatus() == InterviewStatus.SCHEDULED
                        || candidate.getStatus() == InterviewStatus.CONFIRMED
                        || candidate.getStatus() == InterviewStatus.DECLINED)
                .max(java.util.Comparator.comparingInt(Interview::getRoundNumber)
                        .thenComparing(Interview::getId, java.util.Comparator.nullsFirst(Long::compareTo)))
                .orElse(null);
        if (latestActionable == null || !Objects.equals(latestActionable.getId(), interview.getId())) {
            throw new BadRequestException("Chỉ vòng phỏng vấn đang xử lý mới nhất mới có thể được thao tác.");
        }
    }

    private Interview find(Long id) { return interviewRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn #" + id)); }
    private Application loadApplication(Long id) { return applicationRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + id)); }
    private void validateCompany(Application app, Long cid) { if (app == null || app.getJob() == null || app.getJob().getCompany() == null || cid == null || !cid.equals(app.getJob().getCompany().getId())) throw new BadRequestException("Bạn không có quyền thao tác lịch phỏng vấn này."); }
    private String normalizeRoundTitle(String title, int round) {
        String normalized = blankToNull(title);
        if (normalized != null && normalized.length() > 120) {
            throw new FieldValidationException("roundTitle", "Tên vòng phỏng vấn không được vượt quá 120 ký tự.");
        }
        return normalized == null ? "Vòng " + round : normalized;
    }
    private void validateForSchedule(LocalDateTime t, int durationMinutes, String location, String meetingUrl, String interviewer, String note) {
        validateLocation(t, location, meetingUrl, interviewer, note);
        normalizeDuration(durationMinutes);
        LocalDateTime now = LocalDateTime.now(clock);
        if (t == null || !t.isAfter(now)) {
            throw new FieldValidationException("scheduledAt", "Thời gian phỏng vấn phải ở tương lai.");
        }
        LocalDateTime minimumNotice = now.plusHours(RESCHEDULE_MIN_NOTICE_HOURS);
        if (t.isBefore(minimumNotice)) {
            throw new FieldValidationException("scheduledAt", "Thời gian phỏng vấn phải cách thời điểm hiện tại ít nhất "
                    + RESCHEDULE_MIN_NOTICE_HOURS + " giờ để ứng viên, nhà tuyển dụng và người phỏng vấn có đủ thời gian nhận thông báo và chuẩn bị.");
        }
    }
    private void validateForUpdate(LocalDateTime t, int durationMinutes, String location, String meetingUrl, String interviewer, String note, InterviewStatus currentStatus, InterviewStatus requestedStatus, String result) {
        validateLocation(t, location, meetingUrl, interviewer, note);
        normalizeDuration(durationMinutes);
        InterviewStatus target = requestedStatus == null ? currentStatus : requestedStatus;
        if (target == InterviewStatus.COMPLETED && currentStatus != InterviewStatus.COMPLETED) {
            throw new FieldValidationException("status", "Vui lòng dùng chức năng Xác nhận hoàn thành trên lịch phỏng vấn.");
        }
        if ((currentStatus == InterviewStatus.CANCELLED || currentStatus == InterviewStatus.DECLINED || currentStatus == InterviewStatus.NO_SHOW || currentStatus == InterviewStatus.COMPLETED) && target != currentStatus) throw new FieldValidationException("status", "Lịch phỏng vấn đã kết thúc và không thể mở lại từ biểu mẫu này. Hãy tạo một vòng mới.");
        if ((target == InterviewStatus.CONFIRMED || target == InterviewStatus.DECLINED) && target != currentStatus) throw new FieldValidationException("status", "Xác nhận hoặc từ chối lịch phỏng vấn phải do ứng viên thực hiện.");
        if ((target == InterviewStatus.SCHEDULED || target == InterviewStatus.CONFIRMED) && t.isBefore(LocalDateTime.now(clock))) throw new FieldValidationException("scheduledAt", "Lịch phỏng vấn đang chờ xác nhận phải ở tương lai.");
        if ((target == InterviewStatus.COMPLETED || target == InterviewStatus.NO_SHOW) && t.isAfter(LocalDateTime.now(clock))) throw new FieldValidationException("scheduledAt", "Phỏng vấn chỉ có thể đánh dấu hoàn thành/không tham dự sau thời điểm diễn ra.");
        if ((target == InterviewStatus.COMPLETED || target == InterviewStatus.CANCELLED || target == InterviewStatus.NO_SHOW) && (result == null || result.isBlank())) throw new FieldValidationException("result", "Vui lòng nhập kết quả hoặc lý do khi kết thúc lịch phỏng vấn.");
        if (result != null && result.length() > 1000) throw new FieldValidationException("result", "Kết quả / lý do phỏng vấn không được vượt quá 1000 ký tự.");
    }
    private int normalizeDuration(int durationMinutes) {
        if (durationMinutes < MIN_DURATION_MINUTES || durationMinutes > MAX_DURATION_MINUTES) {
            throw new FieldValidationException("durationMinutes", "Thời lượng phỏng vấn phải từ 30 đến 120 phút.");
        }
        return durationMinutes;
    }

    private Job lockJobForApplication(Application application) {
        if (application == null || application.getJob() == null || application.getJob().getId() == null) {
            throw new BadRequestException("Đơn ứng tuyển không gắn với tin tuyển dụng hợp lệ.");
        }
        return jobRepository.findByIdForUpdate(application.getJob().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Tin tuyển dụng không còn tồn tại."));
    }

    private void validateCandidateOwnership(Interview interview, User candidate) {
        if (interview == null || interview.getApplication() == null || interview.getApplication().getCandidate() == null
                || candidate == null || candidate.getId() == null
                || !candidate.getId().equals(interview.getApplication().getCandidate().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác lịch phỏng vấn này.");
        }
    }

    private void ensureNoCandidateConflict(User candidate, LocalDateTime start, int durationMinutes, Long excludeInterviewId) {
        if (candidate == null || candidate.getId() == null || start == null) return;
        int duration = normalizeDuration(durationMinutes);
        LocalDateTime end = start.plusMinutes(duration);
        LocalDateTime from = start.minusMinutes(MAX_DURATION_MINUTES);
        LocalDateTime to = end;
        var activeStatuses = java.util.List.of(InterviewStatus.SCHEDULED, InterviewStatus.CONFIRMED);
        for (Interview other : interviewRepository.findPotentialCandidateConflicts(candidate.getId(), activeStatuses, from, to)) {
            if (excludeInterviewId != null && excludeInterviewId.equals(other.getId())) continue;
            LocalDateTime otherStart = other.getScheduledAt();
            if (otherStart == null) continue;
            LocalDateTime otherEnd = otherStart.plusMinutes(normalizeDuration(other.getDurationMinutes()));
            if (otherStart.isBefore(end) && start.isBefore(otherEnd)) {
                throw new FieldValidationException("scheduledAt", "Ứng viên đang có lịch phỏng vấn khác từ " + other.getScheduledText()
                        + " đến " + DateUtilsText(otherEnd) + ". Vui lòng chọn thời gian khác.");
            }
        }
    }

    private void ensureNoInterviewerConflict(User interviewerUser, LocalDateTime start, int durationMinutes, Long excludeInterviewId) {
        if (interviewerUser == null || interviewerUser.getId() == null || start == null) return;
        int duration = normalizeDuration(durationMinutes);
        LocalDateTime end = start.plusMinutes(duration);
        LocalDateTime from = start.minusMinutes(MAX_DURATION_MINUTES);
        LocalDateTime to = end;
        var activeStatuses = java.util.List.of(InterviewStatus.SCHEDULED, InterviewStatus.CONFIRMED);
        for (Interview other : interviewRepository.findPotentialConflicts(interviewerUser.getId(), activeStatuses, from, to)) {
            if (excludeInterviewId != null && excludeInterviewId.equals(other.getId())) continue;
            LocalDateTime otherStart = other.getScheduledAt();
            if (otherStart == null) continue;
            LocalDateTime otherEnd = otherStart.plusMinutes(normalizeDuration(other.getDurationMinutes()));
            if (otherStart.isBefore(end) && start.isBefore(otherEnd)) {
                throw new FieldValidationException("scheduledAt", "Người phỏng vấn " + other.getInterviewerDisplayName()
                        + " đã có lịch " + other.getDisplayTitle() + " từ " + other.getScheduledText()
                        + " đến " + DateUtilsText(otherEnd) + ". Vui lòng chọn thời gian khác.");
            }
        }
    }

    private void validateLocation(LocalDateTime t, String location, String meetingUrl, String interviewer, String note) {
        if (t == null) throw new FieldValidationException("scheduledAt", "Vui lòng chọn thời gian phỏng vấn.");
        if (interviewer == null || interviewer.isBlank()) throw new FieldValidationException("interviewerUserId", "Vui lòng nhập người phỏng vấn.");
        if (interviewer.length() > 150) throw new FieldValidationException("interviewerUserId", "Tên người phỏng vấn không được vượt quá 150 ký tự.");
        if ((location == null || location.isBlank()) && (meetingUrl == null || meetingUrl.isBlank())) throw new FieldValidationException("locationType", "Phỏng vấn phải có địa điểm hoặc link họp trực tuyến.");
        if (location != null && location.length() > 250) throw new FieldValidationException("officeAddress", "Địa điểm không được vượt quá 250 ký tự.");
        if (meetingUrl != null && !meetingUrl.isBlank()) {
            if (meetingUrl.length() > 500) throw new FieldValidationException("meetingUrl", "Link họp không được vượt quá 500 ký tự.");
            if (!ValidationPolicies.isValidMeetingUrl(meetingUrl)) {
                throw new FieldValidationException("meetingUrl", "Link họp phải dùng HTTPS và thuộc Google Meet hoặc Zoom với định dạng được hỗ trợ.");
            }
        }
        if (note != null && note.length() > 2000) throw new FieldValidationException("note", "Ghi chú không được vượt quá 2000 ký tự.");
    }
    private String blankToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }
    private String normalizeReason(String r, String emptyMessage) { if (r == null || r.isBlank()) throw new BadRequestException(emptyMessage); return r.trim(); }
    private String normalizeReasonField(String r, String emptyMessage) { if (r == null || r.isBlank()) throw new FieldValidationException("reason", emptyMessage); return r.trim(); }
    private String DateUtilsText(LocalDateTime t) { return java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(t); }
    private void notifyEmployer(Interview i, String message) {
        User recipient = userService.recruitmentNotificationRecipient(i.getApplication().getJob().getCompany(), i.getApplication().getJob().getCreatedBy());
        if (recipient != null) notificationService.notify(recipient, NotificationType.INTERVIEW, "Cập nhật từ ứng viên", message, "/employer/candidates?jobId=" + i.getApplication().getJob().getId());
    }
}
