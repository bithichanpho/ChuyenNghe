package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.repository.IJobRepository;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InterviewServiceTest {

    @Mock IInterviewRepository interviewRepository;
    @Mock IApplicationRepository applicationRepository;
    @Mock ApplicationService applicationService;
    @Mock NotificationService notificationService;
    @Mock AuditLogService auditLogService;
    @Mock ICandidateEvaluationRepository candidateEvaluationRepository;
    @Mock UserService userService;
    @Mock IUserRepository userRepository;
    @Mock IJobRepository jobRepository;
    @Spy Clock clock = Clock.systemDefaultZone();
    @InjectMocks InterviewService service;

    Company company;
    User employer;
    User candidate;
    User interviewerUser;
    Application application;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        candidate = user(30, Role.CANDIDATE);
        interviewerUser = user(40, Role.EMPLOYER);
        interviewerUser.setCompany(company);
        interviewerUser.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewerUser.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        interviewerUser.setStatus(UserStatus.ACTIVE);
        application = new Application();
        application.setId(100L);
        application.setCandidate(candidate);
        application.setJob(job(50, company, JobStatus.ACTIVE));
        application.getJob().setCreatedBy(employer);
        doNothing().when(userService).assertCanManageCompany(employer);
        when(applicationRepository.findById(100L)).thenReturn(Optional.of(application));
        when(applicationRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(application));
        when(userRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(interviewerUser));
        when(userRepository.findByIdForUpdate(30L)).thenReturn(Optional.of(candidate));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void interviewerHistoryIsScopedToAssignedRoundsAtRepositoryLevel() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview assigned = new Interview();
        assigned.setId(701L);
        assigned.setApplication(application);
        assigned.setRoundNumber(1);
        assigned.setStatus(InterviewStatus.COMPLETED);
        assigned.setInterviewerUser(interviewerUser);

        doNothing().when(userService).assertCanViewInterviews(interviewerUser);
        when(interviewRepository.findByApplicationIdAndInterviewerUserIdOrderByRoundNumberAscScheduledAtAsc(
                100L, 40L)).thenReturn(java.util.List.of(assigned));

        var result = service.historyFor(application, interviewerUser);

        assertEquals(java.util.List.of(assigned), result);
        verify(interviewRepository).findByApplicationIdAndInterviewerUserIdOrderByRoundNumberAscScheduledAtAsc(100L, 40L);
        verify(interviewRepository, never()).findByApplicationOrderByRoundNumberAscScheduledAtAsc(application);
    }

    @Test
    void recruiterHistoryContainsAllRounds() {
        Interview round1 = new Interview();
        round1.setId(702L);
        round1.setApplication(application);
        round1.setRoundNumber(1);
        Interview round2 = new Interview();
        round2.setId(703L);
        round2.setApplication(application);
        round2.setRoundNumber(2);

        doNothing().when(userService).assertCanViewInterviews(employer);
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application))
                .thenReturn(java.util.List.of(round1, round2));

        assertEquals(2, service.historyFor(application, employer).size());
    }

    @Test
    void scheduleOnlyAllowedFromScreening() {
        application.setStatus(ApplicationStatus.SUBMITTED);
        assertThrows(BadRequestException.class, () -> service.schedule(
                100L, employer, LocalDateTime.now().plusDays(1), null, "HCM", null, "HR", null));
    }

    @Test
    void scheduleRequiresAtLeastThreeHoursNotice() {
        application.setStatus(ApplicationStatus.SCREENING);
        assertThrows(BadRequestException.class, () -> service.schedule(
                100L, employer, LocalDateTime.now().plusHours(2), null, "HCM", null, "HR", null));
    }

    @Test
    void roundTitleAccepts120CharactersAndRejects121WithoutTruncating() {
        application.setStatus(ApplicationStatus.SCREENING);
        Interview saved = service.schedule(100L, employer, LocalDateTime.now().plusDays(1),
                "x".repeat(120), "HCM", null, "HR", null);
        assertEquals(120, saved.getRoundTitle().length());

        application.setStatus(ApplicationStatus.SCREENING);
        FieldValidationException error = assertThrows(FieldValidationException.class,
                () -> service.schedule(100L, employer, LocalDateTime.now().plusDays(1),
                        "x".repeat(121), "HCM", null, "HR", null));
        assertEquals("roundTitle", error.getField());
        verify(interviewRepository, times(1)).save(any(Interview.class));
    }

    @Test
    void serviceEnforcesHttpsAndSupportedMeetingProviders() {
        for (String invalid : new String[]{"http://meet.google.com/abc-defg-hij",
                "https://zoom.us.evil.com/j/123456789", "https://teams.microsoft.com/l/meetup"}) {
            application.setStatus(ApplicationStatus.SCREENING);
            FieldValidationException error = assertThrows(FieldValidationException.class,
                    () -> service.schedule(100L, employer, LocalDateTime.now().plusDays(1),
                            "Online", null, invalid, "HR", null));
            assertEquals("meetingUrl", error.getField());
        }
    }

    @Test
    void serviceAcceptsSupportedGoogleMeetAndZoomHttpsUrls() {
        application.setStatus(ApplicationStatus.SCREENING);
        Interview meet = service.schedule(100L, employer, LocalDateTime.now().plusDays(1),
                "Meet", null, "https://meet.google.com/abc-defg-hij", "HR", null);
        assertEquals("https://meet.google.com/abc-defg-hij", meet.getMeetingUrl());

        application.setStatus(ApplicationStatus.SCREENING);
        Interview zoom = service.schedule(100L, employer, LocalDateTime.now().plusDays(2),
                "Zoom", null, "https://us06web.zoom.us/j/123456789", "HR", null);
        assertEquals("https://us06web.zoom.us/j/123456789", zoom.getMeetingUrl());
    }

    @Test
    void employerCannotMoveFutureInterviewToWithinThreeHoursNotice() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDateTime original = LocalDateTime.now().plusDays(1).withHour(15).withMinute(0).withSecond(0).withNano(0);
        Interview interview = new Interview();
        interview.setId(72L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(original);
        interview.setDurationMinutes(60);
        interview.setLocation("Tầng 8");
        interview.setInterviewerUser(interviewerUser);
        interview.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findById(72L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(72L)).thenReturn(Optional.of(interview));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        assertThrows(BadRequestException.class, () -> service.update(
                72L, employer, LocalDateTime.now().plusHours(2), 60, "Calling interview",
                "Tầng 8", null, 40L, null, InterviewStatus.SCHEDULED, null, interview.getVersion()));
    }

    @Test
    void employerCanEditTitleWithoutThreeHourGuardWhenTimeIsUnchanged() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDateTime original = LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0);
        Interview interview = new Interview();
        interview.setId(73L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(original);
        interview.setDurationMinutes(60);
        interview.setLocation("Tầng 8");
        interview.setInterviewerUser(interviewerUser);
        interview.setInterviewer(interviewerUser.getFullName());
        interview.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findById(73L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(73L)).thenReturn(Optional.of(interview));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        Interview updated = service.update(
                73L, employer, original, 60, "Tên vòng mới",
                "Tầng 8", null, 40L, null, InterviewStatus.SCHEDULED, null, interview.getVersion());

        assertEquals(InterviewStatus.SCHEDULED, updated.getStatus());
        assertEquals("Tên vòng mới", updated.getRoundTitle());
    }

    @Test
    void candidateCannotConfirmWithinOneHourBeforeInterview() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview interview = new Interview();
        interview.setId(74L);
        interview.setApplication(application);
        interview.setScheduledAt(LocalDateTime.now().plusMinutes(45));
        interview.setDurationMinutes(60);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.setInterviewerUser(interviewerUser);
        when(interviewRepository.findById(74L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(74L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(interview));
        when(userRepository.findByIdForUpdate(40L)).thenReturn(Optional.of(interviewerUser));

        assertThrows(BadRequestException.class, () -> service.confirmByCandidate(74L, candidate));
    }

    @Test
    void scheduleRequiresLocationOrMeetingUrl() {
        application.setStatus(ApplicationStatus.SCREENING);
        assertThrows(BadRequestException.class, () -> service.schedule(
                100L, employer, LocalDateTime.now().plusDays(1), null, " ", " ", "HR", null));
    }

    @Test
    void scheduleCreatesInterviewAndAdvancesApplication() {
        application.setStatus(ApplicationStatus.SCREENING);
        Interview result = service.schedule(
                100L, employer, LocalDateTime.now().plusDays(1), "Vòng kỹ thuật", "Quận 1", null, "HR", "Chuẩn bị portfolio");

        assertEquals(InterviewStatus.SCHEDULED, result.getStatus());
        assertEquals(application, result.getApplication());
        verify(applicationService).markInterviewScheduled(100L, employer);
        verify(notificationService).interview(eq(application), any(Interview.class), anyString());
        verify(auditLogService).record(eq(employer), eq("SCHEDULE_INTERVIEW"), eq("INTERVIEW"), any(),
                eq(ApplicationStatus.SCREENING.name()), eq("ROUND_1"), anyString());
    }

    @Test
    void completedInterviewCanKeepPastScheduledTime() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview interview = new Interview();
        interview.setId(7L);
        interview.setApplication(application);
        interview.setScheduledAt(LocalDateTime.now().minusHours(2));
        interview.setDurationMinutes(60);
        interview.setLocation("Quận 1");
        interview.setInterviewerUser(interviewerUser);
        interview.setStatus(InterviewStatus.COMPLETED);
        when(interviewRepository.findById(7L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(interview));

        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);
        Interview updated = service.update(7L, employer, interview.getScheduledAt(), 60, "Vòng kỹ thuật", "Quận 1", null,
                40L, "Đã phỏng vấn", InterviewStatus.COMPLETED, "Đạt", interview.getVersion());

        assertEquals(InterviewStatus.COMPLETED, updated.getStatus());
        assertEquals("Đạt", updated.getResult());
        verify(notificationService).interview(eq(application), any(Interview.class), anyString());
    }

    @Test
    void employerChangingConfirmedInterviewScheduleResetsCandidateConfirmation() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDateTime original = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Interview interview = new Interview();
        interview.setId(70L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(original);
        interview.setDurationMinutes(60);
        interview.setLocation("Tầng 8");
        interview.setInterviewer("Interviewer");
        interview.setInterviewerUser(interviewerUser);
        interview.setStatus(InterviewStatus.CONFIRMED);
        interview.setCandidateRespondedAt(original.minusHours(1));
        interview.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");

        when(interviewRepository.findById(70L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(70L)).thenReturn(Optional.of(interview));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        LocalDateTime changed = original.plusHours(2);
        Interview updated = service.update(70L, employer, changed, 60, "Calling interview",
                "Tầng 8", null, 40L, "", InterviewStatus.CONFIRMED, null, interview.getVersion());

        assertEquals(InterviewStatus.SCHEDULED, updated.getStatus());
        assertNull(updated.getCandidateRespondedAt());
        assertNull(updated.getCandidateResponseNote());
        assertEquals(changed, updated.getScheduledAt());
        verify(notificationService).interview(eq(application), eq(interview), contains("Vui lòng xác nhận lại lịch phỏng vấn"));
    }

    @Test
    void employerEditingTitleOrNoteKeepsCandidateConfirmationButNotifiesCandidate() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDateTime scheduled = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Interview interview = new Interview();
        interview.setId(71L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(scheduled);
        interview.setDurationMinutes(60);
        interview.setLocation("Tầng 8");
        interview.setInterviewer("Interviewer");
        interview.setInterviewerUser(interviewerUser);
        interview.setRoundTitle("Calling interview");
        interview.setNote("Ghi chú cũ");
        interview.setStatus(InterviewStatus.CONFIRMED);
        LocalDateTime respondedAt = scheduled.minusHours(2);
        interview.setCandidateRespondedAt(respondedAt);
        interview.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");

        when(interviewRepository.findById(71L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(71L)).thenReturn(Optional.of(interview));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        Interview updated = service.update(71L, employer, scheduled, 60, "Vòng HR",
                "Tầng 8", null, 40L, "Ghi chú mới", InterviewStatus.CONFIRMED, null, interview.getVersion());

        assertEquals(InterviewStatus.CONFIRMED, updated.getStatus());
        assertEquals(respondedAt, updated.getCandidateRespondedAt());
        assertEquals("Ứng viên đã xác nhận lịch.", updated.getCandidateResponseNote());
        assertEquals("Vòng HR", updated.getRoundTitle());
        assertEquals("Ghi chú mới", updated.getNote());
        verify(notificationService).interview(eq(application), eq(interview), contains("đã được cập nhật"));
    }

    @Test
    void confirmedInterviewCannotSilentlyReturnToScheduledWithoutScheduleChange() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDateTime scheduled = LocalDateTime.now(clock).plusDays(2);
        Interview interview = editableInterview(75L, scheduled, InterviewStatus.CONFIRMED);
        interview.setCandidateRespondedAt(scheduled.minusHours(2));
        interview.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");
        when(interviewRepository.findById(75L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(75L)).thenReturn(Optional.of(interview));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        FieldValidationException error = assertThrows(FieldValidationException.class, () -> service.update(
                75L, employer, scheduled, 60, "Vòng 1", "Tầng 8", null, 40L, null,
                InterviewStatus.SCHEDULED, null, interview.getVersion()));

        assertEquals("status", error.getField());
        assertEquals(InterviewStatus.CONFIRMED, interview.getStatus());
        assertNotNull(interview.getCandidateRespondedAt());
    }

    @Test
    void editingDeclinedInterviewScheduleDoesNotReopenIt() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview declined = editableInterview(76L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.DECLINED);
        declined.setCandidateRespondedAt(LocalDateTime.now(clock));
        declined.setCandidateResponseNote("Bận");
        when(interviewRepository.findById(76L)).thenReturn(Optional.of(declined));
        when(interviewRepository.findByIdForUpdate(76L)).thenReturn(Optional.of(declined));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        Interview updated = service.update(76L, employer, LocalDateTime.now(clock).plusDays(2), 60,
                "Vòng 1", "Tầng 8", null, 40L, null, InterviewStatus.DECLINED, null, declined.getVersion());

        assertEquals(InterviewStatus.DECLINED, updated.getStatus());
        assertNotNull(updated.getCandidateRespondedAt());
        assertEquals("Bận", updated.getCandidateResponseNote());
    }

    @ParameterizedTest
    @EnumSource(value = InterviewStatus.class, names = {"COMPLETED", "CANCELLED", "NO_SHOW"})
    void terminalInterviewCannotBeReopenedByGenericEdit(InterviewStatus terminalStatus) {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview terminal = editableInterview(77L, LocalDateTime.now(clock).minusDays(1), terminalStatus);
        when(interviewRepository.findById(77L)).thenReturn(Optional.of(terminal));
        when(interviewRepository.findByIdForUpdate(77L)).thenReturn(Optional.of(terminal));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        FieldValidationException error = assertThrows(FieldValidationException.class, () -> service.update(
                77L, employer, LocalDateTime.now(clock).plusDays(2), 60, "Vòng 1", "Tầng 8", null,
                40L, null, InterviewStatus.SCHEDULED, null, terminal.getVersion()));

        assertEquals("status", error.getField());
        assertEquals(terminalStatus, terminal.getStatus());
    }

    @Test
    void declinedInterviewCanBeRescheduledWithoutChangingApplicationStatus() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview declined = new Interview();
        declined.setId(9L);
        declined.setApplication(application);
        declined.setScheduledAt(LocalDateTime.now().minusDays(1));
        declined.setStatus(InterviewStatus.DECLINED);
        declined.setCandidateResponseNote("Bận");
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application)).thenReturn(Optional.of(declined));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(declined));

        Interview result = service.schedule(100L, employer, LocalDateTime.now().plusDays(2), "Vòng 2", "Quận 1", null, "HR", null);

        assertNotSame(declined, result, "mỗi vòng phỏng vấn phải là một record riêng");
        assertEquals(2, result.getRoundNumber());
        assertEquals(InterviewStatus.SCHEDULED, result.getStatus());
        assertNull(result.getCandidateResponseNote());
        verify(applicationService, never()).markInterviewScheduled(anyLong(), any());
    }

    @Test
    void candidateCanRequestNewTimeAfterDecliningInterview() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview declined = new Interview();
        declined.setId(11L);
        declined.setApplication(application);
        declined.setScheduledAt(LocalDateTime.now().plusDays(1));
        declined.setDurationMinutes(60);
        declined.setStatus(InterviewStatus.DECLINED);
        declined.setLocation("Quận 1");
        declined.setInterviewer("Interviewer");
        declined.setInterviewerUser(interviewerUser);
        when(interviewRepository.findById(11L)).thenReturn(Optional.of(declined));
        when(interviewRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(declined));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(declined));
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        service.requestReschedule(11L, candidate, LocalDateTime.now().plusDays(2), "Bận lịch cũ");

        assertEquals(InterviewStatus.DECLINED, declined.getStatus());
        assertNotNull(declined.getRequestedScheduledAt());
        assertNotNull(declined.getRescheduleRequestedAt());
        verify(notificationService).notify(eq(employer), eq(NotificationType.INTERVIEW), anyString(), anyString(), anyString());
    }

    @Test
    void duplicateCandidateRescheduleRequestIsRejected() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview interview = new Interview();
        interview.setId(12L);
        interview.setApplication(application);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        interview.setDurationMinutes(60);
        interview.setStatus(InterviewStatus.DECLINED);
        interview.setRescheduleRequestedAt(LocalDateTime.now());
        interview.setRequestedScheduledAt(LocalDateTime.now().plusDays(2));
        when(interviewRepository.findById(12L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(interview));

        assertThrows(BadRequestException.class, () -> service.requestReschedule(12L, candidate,
                LocalDateTime.now().plusDays(3), "Xin đổi tiếp"));
    }

    @Test
    void myInterviewsUsesOwnAssignmentAndSeparatesPendingFromEvaluated() {
        doNothing().when(userService).assertCanViewInterviews(interviewerUser);
        LocalDateTime now = LocalDateTime.now(clock);
        Interview upcoming = assignedInterview(701L, InterviewStatus.CONFIRMED, now.plusDays(1));
        Interview pending = assignedInterview(702L, InterviewStatus.COMPLETED, now.minusDays(1));
        Interview evaluated = assignedInterview(703L, InterviewStatus.COMPLETED, now.minusDays(2));
        Interview cancelled = assignedInterview(704L, InterviewStatus.CANCELLED, now.minusDays(3));
        when(interviewRepository.findWorkspaceByInterviewerUserId(40L))
                .thenReturn(java.util.List.of(cancelled, evaluated, pending, upcoming));
        when(candidateEvaluationRepository.findEvaluatedInterviewIds(eq(40L), anyCollection()))
                .thenReturn(java.util.List.of(703L));

        InterviewService.MyInterviews result = service.myInterviews(interviewerUser);

        assertEquals(java.util.List.of(upcoming), result.upcoming());
        assertEquals(java.util.List.of(pending), result.pendingEvaluation());
        assertEquals(java.util.List.of(evaluated), result.evaluated());
        assertEquals(java.util.List.of(cancelled), result.history());
        verify(interviewRepository).findWorkspaceByInterviewerUserId(40L);
    }

    @Test
    void myInterviewsRejectsNonInterviewerBeforeQuery() {
        doNothing().when(userService).assertCanViewInterviews(employer);
        assertThrows(BadRequestException.class, () -> service.myInterviews(employer));
        verify(interviewRepository, never()).findWorkspaceByInterviewerUserId(anyLong());
    }

    private Interview assignedInterview(Long id, InterviewStatus status, LocalDateTime scheduledAt) {
        Interview interview = new Interview();
        interview.setId(id);
        interview.setApplication(application);
        interview.setInterviewerUser(interviewerUser);
        interview.setStatus(status);
        interview.setScheduledAt(scheduledAt);
        return interview;
    }

    private Interview editableInterview(Long id, LocalDateTime scheduledAt, InterviewStatus status) {
        Interview interview = new Interview();
        interview.setId(id);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(scheduledAt);
        interview.setDurationMinutes(60);
        interview.setLocation("Tầng 8");
        interview.setInterviewer(interviewerUser.getFullName());
        interview.setInterviewerUser(interviewerUser);
        interview.setStatus(status);
        return interview;
    }

    @Test
    void invalidCandidateRequestedTimeIsReportedOnRequestedAt() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview interview = new Interview();
        interview.setId(13L);
        interview.setApplication(application);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        interview.setDurationMinutes(60);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.setLocation("Quận 1");
        interview.setInterviewer("Interviewer");
        when(interviewRepository.findById(13L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(13L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(interview));

        FieldValidationException error = assertThrows(FieldValidationException.class,
                () -> service.requestReschedule(13L, candidate, LocalDateTime.now().minusMinutes(1), "Xin đổi lịch"));

        assertEquals("requestedAt", error.getField());
    }

    @Test
    void pendingInterviewCannotBeScheduledAgain() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview pending = new Interview();
        pending.setApplication(application);
        pending.setScheduledAt(LocalDateTime.now().plusDays(1));
        pending.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application)).thenReturn(Optional.of(pending));
        assertThrows(BadRequestException.class, () -> service.schedule(
                100L, employer, LocalDateTime.now().plusDays(2), null, "Quận 1", null, "HR", null));
    }
    @Test
    void nextCompletedRoundCreatesNewInterviewRecord() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview completed = new Interview();
        completed.setId(8L); completed.setApplication(application); completed.setRoundNumber(1);
        completed.setScheduledAt(LocalDateTime.now().minusDays(1)); completed.setStatus(InterviewStatus.COMPLETED);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application)).thenReturn(Optional.of(completed));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(completed));

        Interview result = service.schedule(100L, employer, LocalDateTime.now().plusDays(2), "Vòng kỹ thuật", "Quận 1", null, "Tech Lead", null);
        assertEquals(2, result.getRoundNumber());
        assertNotSame(completed, result);
        verify(applicationService, never()).markInterviewScheduled(anyLong(), any());
    }

    @Test
    void rejectsOverlappingScheduleForSameInterviewer() {
        application.setStatus(ApplicationStatus.SCREENING);
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);
        Interview existing = new Interview();
        existing.setId(77L);
        existing.setApplication(application);
        existing.setScheduledAt(LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0));
        existing.setDurationMinutes(60);
        existing.setInterviewerUser(interviewerUser);
        existing.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findPotentialConflicts(eq(40L), anyList(), any(), any()))
                .thenReturn(java.util.List.of(existing));

        assertThrows(BadRequestException.class, () -> service.schedule(
                100L, employer, existing.getScheduledAt().plusMinutes(30), 60,
                "Vòng kỹ thuật", "Quận 1", null, 40L, null));
        verify(interviewRepository, never()).save(any(Interview.class));
    }

    @Test
    void allowsAdjacentSchedulesWithoutOverlap() {
        application.setStatus(ApplicationStatus.SCREENING);
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);
        LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Interview existing = new Interview();
        existing.setId(78L);
        existing.setApplication(application);
        existing.setScheduledAt(start);
        existing.setDurationMinutes(60);
        existing.setInterviewerUser(interviewerUser);
        existing.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findPotentialConflicts(eq(40L), anyList(), any(), any()))
                .thenReturn(java.util.List.of(existing));

        Interview result = service.schedule(100L, employer, start.plusMinutes(60), 60,
                "Vòng kỹ thuật", "Quận 1", null, 40L, null);

        assertEquals(start.plusMinutes(60), result.getScheduledAt());
        verify(interviewRepository).save(any(Interview.class));
    }

    @Test
    void rejectsUpdateWhenNewTimeOverlapsAssignedInterview() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview current = new Interview();
        current.setId(80L); current.setApplication(application); current.setRoundNumber(1);
        current.setScheduledAt(LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0));
        current.setDurationMinutes(60); current.setStatus(InterviewStatus.SCHEDULED);
        current.setInterviewerUser(interviewerUser);
        when(interviewRepository.findById(80L)).thenReturn(Optional.of(current));
        when(interviewRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(current));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        Interview other = new Interview();
        other.setId(81L); other.setApplication(application); other.setRoundNumber(2);
        other.setScheduledAt(current.getScheduledAt().plusMinutes(30));
        other.setDurationMinutes(60); other.setStatus(InterviewStatus.SCHEDULED);
        other.setInterviewerUser(interviewerUser);
        when(interviewRepository.findPotentialConflicts(eq(40L), anyList(), any(), any()))
                .thenReturn(java.util.List.of(other));

        assertThrows(BadRequestException.class, () -> service.update(80L, employer, current.getScheduledAt(), 60,
                "Vòng 1", "Quận 1", null, 40L, "", InterviewStatus.SCHEDULED, null, current.getVersion()));
        verify(interviewRepository, never()).save(any(Interview.class));
    }

    @Test
    void staleInterviewVersionIsRejected() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview current = new Interview();
        current.setId(82L);
        current.setApplication(application);
        current.setScheduledAt(LocalDateTime.now().plusDays(3));
        current.setDurationMinutes(60);
        current.setStatus(InterviewStatus.SCHEDULED);
        current.setVersion(2L);
        when(interviewRepository.findById(82L)).thenReturn(Optional.of(current));
        when(interviewRepository.findByIdForUpdate(82L)).thenReturn(Optional.of(current));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        assertThrows(vn.chuyennghe.common.exception.ConflictException.class, () -> service.update(82L, employer,
                current.getScheduledAt(), 60, "Vòng 1", "Quận 1", null, 40L, "",
                InterviewStatus.SCHEDULED, null, 1L));
        verify(interviewRepository, never()).save(any(Interview.class));
    }

    @Test
    void missingInterviewVersionIsRejected() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview current = editableInterview(83L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.SCHEDULED);
        when(interviewRepository.findById(83L)).thenReturn(Optional.of(current));
        when(interviewRepository.findByIdForUpdate(83L)).thenReturn(Optional.of(current));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        assertThrows(vn.chuyennghe.common.exception.ConflictException.class, () -> service.update(83L, employer,
                current.getScheduledAt(), 60, "Vòng 1", "Tầng 8", null, 40L, "",
                InterviewStatus.SCHEDULED, null, null));
    }

    @Test
    void oldRoundCannotBeRescheduledWhenNewerActionableRoundExists() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview oldRound = editableInterview(84L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.DECLINED);
        Interview latestRound = editableInterview(85L, LocalDateTime.now(clock).plusDays(2), InterviewStatus.SCHEDULED);
        oldRound.setRoundNumber(1);
        latestRound.setRoundNumber(2);
        when(interviewRepository.findById(84L)).thenReturn(Optional.of(oldRound));
        when(interviewRepository.findByIdForUpdate(84L)).thenReturn(Optional.of(oldRound));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application))
                .thenReturn(java.util.List.of(oldRound, latestRound));

        assertThrows(BadRequestException.class, () -> service.requestReschedule(
                84L, candidate, LocalDateTime.now(clock).plusDays(3), "Xin đổi lịch"));
        assertNull(oldRound.getRescheduleRequestedAt());
    }

    @Test
    void pendingReschedulePreventsCreatingAnotherRound() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview declined = editableInterview(86L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.DECLINED);
        declined.setRequestedScheduledAt(LocalDateTime.now(clock).plusDays(2));
        declined.setRescheduleRequestedAt(LocalDateTime.now(clock));
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application))
                .thenReturn(Optional.of(declined));

        assertThrows(BadRequestException.class, () -> service.schedule(100L, employer,
                LocalDateTime.now(clock).plusDays(3), "Vòng 2", "HCM", null, "HR", null));
        verify(interviewRepository, never()).save(any(Interview.class));
    }

    @Test
    void acceptingRescheduleRevalidatesNoticeAndConflicts() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview pending = editableInterview(87L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.DECLINED);
        pending.setRescheduleRequestedAt(LocalDateTime.now(clock).minusHours(1));
        pending.setRequestedScheduledAt(LocalDateTime.now(clock).plusHours(2));
        when(interviewRepository.findById(87L)).thenReturn(Optional.of(pending));
        when(interviewRepository.findByIdForUpdate(87L)).thenReturn(Optional.of(pending));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application))
                .thenReturn(java.util.List.of(pending));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        assertThrows(BadRequestException.class,
                () -> service.acceptRescheduleRequest(87L, employer, pending.getVersion()));
        assertNotNull(pending.getRescheduleRequestedAt());

        pending.setRequestedScheduledAt(LocalDateTime.now(clock).plusHours(5));
        Interview conflict = editableInterview(88L, pending.getRequestedScheduledAt(), InterviewStatus.SCHEDULED);
        when(interviewRepository.findPotentialConflicts(eq(40L), anyList(), any(), any()))
                .thenReturn(java.util.List.of(conflict));
        assertThrows(BadRequestException.class,
                () -> service.acceptRescheduleRequest(87L, employer, pending.getVersion()));
        assertNotNull(pending.getRescheduleRequestedAt());
    }

    @Test
    void acceptingValidRescheduleClearsRequestAndRequiresVersion() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview pending = editableInterview(89L, LocalDateTime.now(clock).plusDays(1), InterviewStatus.DECLINED);
        LocalDateTime requested = LocalDateTime.now(clock).plusHours(5);
        pending.setRescheduleRequestedAt(LocalDateTime.now(clock).minusHours(1));
        pending.setRequestedScheduledAt(requested);
        when(interviewRepository.findById(89L)).thenReturn(Optional.of(pending));
        when(interviewRepository.findByIdForUpdate(89L)).thenReturn(Optional.of(pending));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application))
                .thenReturn(java.util.List.of(pending));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewerUser);

        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.acceptRescheduleRequest(89L, employer, null));
        service.acceptRescheduleRequest(89L, employer, pending.getVersion());

        assertEquals(requested, pending.getScheduledAt());
        assertEquals(InterviewStatus.SCHEDULED, pending.getStatus());
        assertNull(pending.getRescheduleRequestedAt());
        assertNull(pending.getRequestedScheduledAt());
    }

    @Test
    void assignedInterviewerCanExplicitlyMarkNoShowButOtherInterviewerCannot() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview elapsed = editableInterview(90L, LocalDateTime.now(clock).minusHours(1), InterviewStatus.CONFIRMED);
        when(interviewRepository.findById(90L)).thenReturn(Optional.of(elapsed));
        when(interviewRepository.findByIdForUpdate(90L)).thenReturn(Optional.of(elapsed));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application))
                .thenReturn(java.util.List.of(elapsed));
        doNothing().when(userService).assertCanViewInterviews(interviewerUser);

        service.markNoShow(90L, interviewerUser, "Ứng viên không tham dự", elapsed.getVersion());

        assertEquals(InterviewStatus.NO_SHOW, elapsed.getStatus());
        assertEquals("Ứng viên không tham dự", elapsed.getResult());
        verify(auditLogService).record(eq(interviewerUser), eq("MARK_INTERVIEW_NO_SHOW"), eq("INTERVIEW"),
                eq(90L), eq(InterviewStatus.CONFIRMED.name()), eq(InterviewStatus.NO_SHOW.name()), contains("không tham dự"));

        User other = user(41, Role.EMPLOYER);
        other.setCompany(company);
        other.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        doNothing().when(userService).assertCanViewInterviews(other);
        Interview another = editableInterview(91L, LocalDateTime.now(clock).minusHours(1), InterviewStatus.CONFIRMED);
        when(interviewRepository.findById(91L)).thenReturn(Optional.of(another));
        assertThrows(BadRequestException.class,
                () -> service.markNoShow(91L, other, "Không thấy ứng viên", another.getVersion()));
        assertEquals(InterviewStatus.CONFIRMED, another.getStatus());
    }

}
