package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IInterviewRepository;

import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InterviewLifecycleServiceTest {

    @Mock IInterviewRepository interviewRepository;
    @Mock IApplicationRepository applicationRepository;
    @Mock vn.chuyennghe.repository.IJobRepository jobRepository;
    @Mock ApplicationService applicationService;
    @Mock NotificationService notificationService;
    @Mock AuditLogService auditLogService;
    @Mock vn.chuyennghe.repository.ICandidateEvaluationRepository candidateEvaluationRepository;
    @Mock UserService userService;
    @Mock vn.chuyennghe.repository.IUserRepository userRepository;
    @Spy Clock clock = Clock.systemDefaultZone();
    @InjectMocks InterviewService service;

    Company company;
    User employer;
    User candidate;
    User interviewer;
    Application application;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        candidate = user(30, Role.CANDIDATE);
        interviewer = employer(40, company, UserStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);

        application = new Application();
        application.setId(100L);
        application.setCandidate(candidate);
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.setJob(job(50, company, JobStatus.ACTIVE));
        application.getJob().setCreatedBy(employer);
    }

    @Test
    void sendsOneReminderWithinTwentyFourHours() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 10, 0);
        Interview interview = interview(now.plusHours(20), InterviewStatus.CONFIRMED);
        interview.setId(7L);
        when(interviewRepository.findById(7L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(interview));
        stubLifecycleLocks();
        when(notificationService.interview(eq(application), eq(interview), anyString())).thenReturn(null);

        assertTrue(service.processLifecycle(7L, now));
        assertEquals(now, interview.getReminderSentAt());
        verify(notificationService).interview(eq(application), eq(interview), contains("Nhắc lịch"));
        verify(interviewRepository).findByIdForUpdate(7L);
    }

    @Test
    void doesNotSendReminderAgainAfterItWasSent() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 10, 0);
        Interview interview = interview(now.plusHours(20), InterviewStatus.SCHEDULED);
        interview.setId(8L);
        interview.setReminderSentAt(now.minusHours(1));
        when(interviewRepository.findById(8L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(interview));
        stubLifecycleLocks();

        assertFalse(service.processLifecycle(8L, now));
        verify(notificationService, never()).interview(any(Application.class), any(Interview.class), anyString());
    }

    @Test
    void resetsReminderWhenScheduleChangesToNewFutureSlot() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 10, 0);
        Interview interview = interview(now.plusDays(1), InterviewStatus.CONFIRMED);
        interview.setReminderSentAt(now.minusHours(1));
        interview.setDurationMinutes(60);
        interview.setLocation("Quận 1");
        interview.setInterviewerUser(interviewer);
        interview.setId(9L);
        when(interviewRepository.findById(9L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(interview));
        when(userRepository.findByIdForUpdate(candidate.getId())).thenReturn(Optional.of(candidate));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(applicationRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(application));
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));
        when(userService.requireActiveInterviewer(employer, 40L)).thenReturn(interviewer);
        doNothing().when(userService).assertCanManageInterviews(employer);

        service.update(9L, employer, LocalDateTime.now(clock).plusHours(10), 60, "Vòng mới", "Quận 1", null,
                40L, null, InterviewStatus.SCHEDULED, null, interview.getVersion());

        assertNull(interview.getReminderSentAt());
    }

    @Test
    void elapsedInterviewIsNotAutomaticallyMarkedNoShow() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 12, 31);
        Interview interview = interview(now.minusMinutes(151), InterviewStatus.CONFIRMED);
        interview.setId(10L);
        interview.setDurationMinutes(120);
        interview.setInterviewerUser(interviewer);
        LocalDateTime respondedAt = now.minusDays(1);
        interview.setCandidateRespondedAt(respondedAt);
        interview.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        interview.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");
        when(interviewRepository.findById(10L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(interview));
        stubLifecycleLocks();
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));
        when(notificationService.interview(eq(application), eq(interview), anyString())).thenReturn(null);
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        assertFalse(service.processLifecycle(10L, now));

        assertEquals(InterviewStatus.CONFIRMED, interview.getStatus());
        assertEquals(respondedAt, interview.getCandidateRespondedAt());
        assertEquals(CandidateInterviewResponse.CONFIRMED, interview.getCandidateResponseType());
        assertEquals("Ứng viên đã xác nhận lịch.", interview.getCandidateResponseNote());
        assertNull(interview.getResult());
        verifyNoInteractions(notificationService, auditLogService);
    }

    @Test
    void doesNotMarkNoShowBeforeEndPlusGrace() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 12, 29);
        Interview interview = interview(now.minusMinutes(149), InterviewStatus.SCHEDULED);
        interview.setId(11L);
        interview.setDurationMinutes(120);
        when(interviewRepository.findById(11L)).thenReturn(Optional.of(interview));
        when(interviewRepository.findByIdForUpdate(11L)).thenReturn(Optional.of(interview));
        stubLifecycleLocks();

        assertFalse(service.processLifecycle(11L, now));
        assertEquals(InterviewStatus.SCHEDULED, interview.getStatus());
    }

    @Test
    void candidateConfirmUsesLockedInterviewState() {
        LocalDateTime now = LocalDateTime.now();
        Interview scheduled = interview(now.plusHours(2), InterviewStatus.SCHEDULED);
        scheduled.setId(20L);
        scheduled.setInterviewerUser(interviewer);
        when(interviewRepository.findById(20L)).thenReturn(Optional.of(scheduled));
        when(userRepository.findByIdForUpdate(candidate.getId())).thenReturn(Optional.of(candidate));
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(applicationRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(application));
        when(interviewRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(scheduled));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(scheduled));
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        assertDoesNotThrow(() -> service.confirmByCandidate(20L, candidate));
        assertEquals(InterviewStatus.CONFIRMED, scheduled.getStatus());
        assertEquals(CandidateInterviewResponse.CONFIRMED, scheduled.getCandidateResponseType());
        verify(userRepository).findByIdForUpdate(candidate.getId());
        verify(jobRepository).findByIdForUpdate(50L);
        verify(applicationRepository).findByIdForUpdate(100L);
        verify(userRepository).findByIdForUpdate(interviewer.getId());
        verify(interviewRepository).findByIdForUpdate(20L);
    }

    @Test
    void candidateDeclineUsesLockedInterviewState() {
        LocalDateTime now = LocalDateTime.now();
        Interview scheduled = interview(now.plusHours(2), InterviewStatus.SCHEDULED);
        scheduled.setId(21L);
        scheduled.setInterviewerUser(interviewer);
        when(interviewRepository.findById(21L)).thenReturn(Optional.of(scheduled));
        when(userRepository.findByIdForUpdate(candidate.getId())).thenReturn(Optional.of(candidate));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(applicationRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(application));
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));
        when(interviewRepository.findByIdForUpdate(21L)).thenReturn(Optional.of(scheduled));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(scheduled));
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        assertDoesNotThrow(() -> service.declineByCandidate(21L, candidate, "Không thể tham dự"));
        assertEquals(InterviewStatus.DECLINED, scheduled.getStatus());
        assertEquals(CandidateInterviewResponse.DECLINED, scheduled.getCandidateResponseType());
        verify(userRepository).findByIdForUpdate(candidate.getId());
        verify(jobRepository).findByIdForUpdate(50L);
        verify(applicationRepository).findByIdForUpdate(100L);
        verify(userRepository).findByIdForUpdate(interviewer.getId());
        verify(interviewRepository).findByIdForUpdate(21L);
    }

    @Test
    void scheduledInterviewCanBeConfirmedThenDeclinedBeforeItStarts() {
        Interview scheduled = interview(LocalDateTime.now(clock).plusHours(2), InterviewStatus.SCHEDULED);
        scheduled.setId(22L);
        scheduled.setInterviewerUser(interviewer);
        when(interviewRepository.findById(22L)).thenReturn(Optional.of(scheduled));
        when(interviewRepository.findByIdForUpdate(22L)).thenReturn(Optional.of(scheduled));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(scheduled));
        stubLifecycleLocks();
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        service.confirmByCandidate(22L, candidate);
        assertEquals(InterviewStatus.CONFIRMED, scheduled.getStatus());
        service.declineByCandidate(22L, candidate, "Không thể tham dự");

        assertEquals(InterviewStatus.DECLINED, scheduled.getStatus());
        assertNotNull(scheduled.getCandidateRespondedAt());
    }

    @Test
    void confirmedInterviewCannotBeDeclinedAfterItStarts() {
        Interview confirmed = interview(LocalDateTime.now(clock).minusMinutes(1), InterviewStatus.CONFIRMED);
        confirmed.setId(23L);
        confirmed.setInterviewerUser(interviewer);
        when(interviewRepository.findById(23L)).thenReturn(Optional.of(confirmed));
        when(interviewRepository.findByIdForUpdate(23L)).thenReturn(Optional.of(confirmed));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(confirmed));
        stubLifecycleLocks();
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));

        assertThrows(vn.chuyennghe.common.exception.BadRequestException.class,
                () -> service.declineByCandidate(23L, candidate, "Không thể tham dự"));
        assertEquals(InterviewStatus.CONFIRMED, confirmed.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = InterviewStatus.class, names = {"SCHEDULED", "CONFIRMED"})
    void rescheduleAfterInterviewStartsIsRejectedAndUsesCanonicalLockOrder(InterviewStatus status) {
        Interview started = interview(LocalDateTime.now(clock).minusMinutes(15), status);
        started.setId(24L);
        started.setLocation("Quận 1");
        started.setInterviewer("Interviewer");
        started.setInterviewerUser(interviewer);
        when(interviewRepository.findById(24L)).thenReturn(Optional.of(started));
        when(interviewRepository.findByIdForUpdate(24L)).thenReturn(Optional.of(started));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(java.util.List.of(started));
        stubLifecycleLocks();
        when(userRepository.findByIdForUpdate(interviewer.getId())).thenReturn(Optional.of(interviewer));

        assertThrows(vn.chuyennghe.common.exception.BadRequestException.class,
                () -> service.requestReschedule(24L, candidate, LocalDateTime.now(clock).plusHours(5), "Xin đổi lịch"));

        var order = inOrder(userRepository, jobRepository, applicationRepository, interviewRepository);
        order.verify(userRepository).findByIdForUpdate(candidate.getId());
        order.verify(jobRepository).findByIdForUpdate(50L);
        order.verify(applicationRepository).findByIdForUpdate(100L);
        order.verify(userRepository).findByIdForUpdate(interviewer.getId());
        order.verify(interviewRepository).findByIdForUpdate(24L);
        assertEquals(status, started.getStatus());
    }

    private void stubLifecycleLocks() {
        when(userRepository.findByIdForUpdate(candidate.getId())).thenReturn(Optional.of(candidate));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(applicationRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(application));
    }

    private Interview interview(LocalDateTime scheduledAt, InterviewStatus status) {
        Interview i = new Interview();
        i.setId(7L);
        i.setApplication(application);
        i.setRoundNumber(1);
        i.setScheduledAt(scheduledAt);
        i.setDurationMinutes(60);
        i.setStatus(status);
        return i;
    }
}
