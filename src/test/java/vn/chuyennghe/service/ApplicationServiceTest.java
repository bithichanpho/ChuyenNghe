package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ProfileIncompleteException;
import vn.chuyennghe.event.CandidateAccountLockedEvent;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.model.entity.ApplicationEvent.EventState;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.repository.IOfferRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IJobRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ApplicationServiceTest {

    @Mock IApplicationRepository applicationRepository;
    @Mock ICandidateProfileRepository profileRepository;
    @Mock FileStorageService fileStorageService;
    @Mock NotificationService notificationService;
    @Mock AuditLogService auditLogService;
    @Mock IOfferRepository offerRepository;
    @Mock IInterviewRepository interviewRepository;
    @Mock IJobRepository jobRepository;
    @Mock UserService userService;
    @Mock IApplicationStatusHistoryRepository statusHistoryRepository;
    @Spy Clock clock = Clock.systemDefaultZone();
    @InjectMocks ApplicationService service;

    Company company;
    Company otherCompany;
    User candidate;
    User employer;
    Job job;

    @BeforeEach
    void setUp() {
        company = company(1);
        otherCompany = company(2);
        candidate = user(10, Role.CANDIDATE);
        employer = employer(20, company, UserStatus.ACTIVE);
        job = job(100, company, JobStatus.ACTIVE);
        job.setCreatedBy(employer);
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection())).thenReturn(false);
        when(jobRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.of(job));
        when(applicationRepository.findJobIdByApplicationId(anyLong())).thenReturn(Optional.of(100L));
        when(profileRepository.findByUser(candidate)).thenReturn(Optional.of(profile(candidate, 6)));
        when(applicationRepository.saveAndFlush(any(Application.class))).thenAnswer(i -> {
            Application a = i.getArgument(0);
            if (a.getId() == null) a.setId(500L);
            return a;
        });
    }

    /** Một đơn mới nộp, có đủ 4 mốc như khi gọi apply(). */
    private Application newApp() {
        Application app = service.apply(job, candidate, "Xin chào");
        app.setId(500L);
        when(applicationRepository.findById(500L)).thenReturn(Optional.of(app));
        return app;
    }

    /* ---------------- apply ---------------- */

    @Test
    void candidateCannotReadAnotherCandidatesApplicationSnapshot() {
        Application app = new Application();
        app.setId(501L);
        app.setCandidate(candidate);
        when(applicationRepository.findById(501L)).thenReturn(Optional.of(app));
        User otherCandidate = user(11, Role.CANDIDATE);

        assertThrows(BadRequestException.class, () -> service.findByIdForCandidate(501L, otherCandidate));
        assertSame(app, service.findByIdForCandidate(501L, candidate));
    }

    @Test
    void applyCreatesSubmittedApplicationWithSnapshotAndTimeline() {
        Application app = service.apply(job, candidate, "  Em rất quan tâm  ");

        assertEquals(ApplicationStatus.SUBMITTED, app.getStatus());
        assertEquals("Em rất quan tâm", app.getCoverNote());
        assertEquals("Frontend Dev", app.getSnapshotTitle());
        assertEquals(candidate.getEmail(), app.getSnapshotEmail());
        assertEquals(4, app.getEvents().size());
        assertEquals(EventState.CURRENT, app.getEvents().get(0).getState());
        assertNotNull(app.getEvents().get(0).getEventTime());
        assertEquals(EventState.NONE, app.getEvents().get(1).getState());
    }

    @Test
    void applyRejectsJobThatIsNotActive() {
        job.setStatus(JobStatus.PENDING_APPROVAL);
        assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
        job.setStatus(JobStatus.CLOSED);
        assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
    }

    @Test
    void applyRejectsAfterDeadline() {
        job.setDeadline(LocalDate.now().minusDays(1));
        assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
    }

    @Test
    void applyRejectsDuplicate() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(eq(100L), eq(10L), anyCollection())).thenReturn(true);
        assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
    }

    @Test
    void applyAllowsReapplyAfterPreviousApplicationIsWithdrawn() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection()))
                .thenReturn(false);

        Application previous = new Application();
        previous.setId(400L);
        previous.setJob(job);
        previous.setCandidate(candidate);
        previous.setStatus(ApplicationStatus.WITHDRAWN);
        previous.setAppliedAt(LocalDateTime.now().minusDays(2));
        when(applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(100L, 10L))
                .thenReturn(Optional.of(previous));

        Application fresh = service.apply(job, candidate, "Nộp lại sau khi đã rút đơn trước đó");

        assertEquals(ApplicationStatus.SUBMITTED, fresh.getStatus());
        assertNotEquals(previous.getId(), fresh.getId());
        verify(applicationRepository).saveAndFlush(any(Application.class));
    }

    @Test
    void canReapplyAfterRejectedOrOfferDeclinedButNotAfterAccepted() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection()))
                .thenReturn(false);

        Application rejected = new Application();
        rejected.setId(402L);
        rejected.setJob(job);
        rejected.setCandidate(candidate);
        rejected.setStatus(ApplicationStatus.REJECTED);
        rejected.setAppliedAt(LocalDateTime.now().minusDays(3));
        when(applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(100L, 10L))
                .thenReturn(Optional.of(rejected));
        assertTrue(service.canReapply(candidate.getId(), job.getId()));

        Offer declinedOffer = new Offer();
        declinedOffer.setStatus(OfferStatus.DECLINED);
        Application declined = new Application();
        declined.setId(403L);
        declined.setJob(job);
        declined.setCandidate(candidate);
        declined.setStatus(ApplicationStatus.WITHDRAWN);
        declined.setOffer(declinedOffer);
        declined.setAppliedAt(LocalDateTime.now().minusDays(2));
        when(applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(100L, 10L))
                .thenReturn(Optional.of(declined));
        assertTrue(service.canReapply(candidate.getId(), job.getId()));
    }

    @Test
    void applyBlocksReapplyWhenPreviousApplicationIsStillOpen() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(eq(100L), eq(10L), anyCollection()))
                .thenReturn(true);

        assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
    }

    @Test
    void applyRejectsCreatingNewAttemptAfterAcceptedApplication() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection()))
                .thenReturn(false);
        Application accepted = new Application();
        accepted.setId(401L);
        accepted.setJob(job);
        accepted.setCandidate(candidate);
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        accepted.setAppliedAt(LocalDateTime.now().minusDays(2));
        when(applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(100L, 10L))
                .thenReturn(Optional.of(accepted));

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.apply(job, candidate, null));
        assertTrue(ex.getMessage().contains("được tuyển"));
        verify(applicationRepository, never()).saveAndFlush(any(Application.class));
    }

    @Test
    void applyBlocksReapplyAfterAcceptedApplication() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection()))
                .thenReturn(false);
        Application accepted = new Application();
        accepted.setId(401L);
        accepted.setJob(job);
        accepted.setCandidate(candidate);
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        accepted.setAppliedAt(LocalDateTime.now().minusDays(2));
        when(applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(100L, 10L))
                .thenReturn(Optional.of(accepted));

        // canReapply() documents and enforces the rule that a hired candidate cannot submit again.
        assertFalse(service.canReapply(candidate.getId(), job.getId()));
    }

    @Test
    void hasAppliedIsFalseForTerminalApplicationSoUiCanShowReapply() {
        when(applicationRepository.existsByJobIdAndCandidateIdAndStatusIn(any(), any(), anyCollection()))
                .thenReturn(false);

        assertFalse(service.hasApplied(candidate.getId(), job.getId()));
    }

    @Test
    void applyRequiresMinimumProfile() {
        when(profileRepository.findByUser(candidate)).thenReturn(Optional.of(profile(candidate, 2))); // thiếu hồ sơ
        assertThrows(ProfileIncompleteException.class, () -> service.apply(job, candidate, null));

        when(profileRepository.findByUser(candidate)).thenReturn(Optional.empty());
        assertThrows(ProfileIncompleteException.class, () -> service.apply(job, candidate, null));

        when(profileRepository.findByUser(candidate)).thenReturn(Optional.of(profile(candidate, 5)));
        assertThrows(ProfileIncompleteException.class, () -> service.apply(job, candidate, null));

        when(profileRepository.findByUser(candidate)).thenReturn(Optional.of(profile(candidate, 6)));
        assertDoesNotThrow(() -> service.apply(job, candidate, null));
    }

    @Test
    void onlyCandidatesCanApply() {
        User employer = employer(20, company, UserStatus.ACTIVE);
        assertThrows(BadRequestException.class, () -> service.apply(job, employer, null));
    }

    @Test
    void uploadedCvDoesNotRequireCompleteWebProfile() {
        when(profileRepository.findByUser(candidate)).thenReturn(Optional.of(profile(candidate, 1)));
        MockMultipartFile cv = new MockMultipartFile("cv", "trang-cv.pdf", "application/pdf", "%PDF-1.7\nhello".getBytes());
        FileStorageService.StoredFile stored = new FileStorageService.StoredFile("trang-cv.pdf", "/tmp/application-500.pdf");
        when(fileStorageService.storeApplicationCv(any(), anyLong())).thenReturn(stored);

        Application app = service.applyWithUploadedCv(job, candidate, "CV tu may", cv);

        assertEquals(ApplicationSubmissionType.UPLOADED_CV, app.getSubmissionType());
        assertEquals("trang-cv.pdf", app.getSnapshotCvOriginalName());
        assertEquals("/tmp/application-500.pdf", app.getSnapshotCvStoredPath());
    }

    /* ---------------- updateStatus (nhà tuyển dụng) ---------------- */

    @Test
    void employerWalksHappyPathAndTimelineFollows() {
        Application app = newApp();

        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        assertEquals(EventState.DONE, app.getEvents().get(0).getState());
        assertEquals(EventState.CURRENT, app.getEvents().get(1).getState());
        assertNotNull(app.getEvents().get(1).getEventTime());

        service.markInterviewScheduled(500L, employer);
        assertEquals(EventState.DONE, app.getEvents().get(1).getState());
        assertEquals(EventState.CURRENT, app.getEvents().get(2).getState());

        attachPendingOffer(app);
        service.markOfferSent(500L, employer);
        assertEquals(EventState.DONE, app.getEvents().get(2).getState());
        assertEquals(EventState.CURRENT, app.getEvents().get(3).getState());
        assertEquals("Đề nghị làm việc", app.getEvents().get(3).getNote());
        assertEquals(4, app.getEvents().size());
        assertEquals(ApplicationStatus.OFFER, app.getStatus());
    }

    @Test
    void cannotSkipSteps() {
        newApp();
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> service.markInterviewScheduled(500L, employer));
        assertTrue(ex.getMessage().contains("Không thể chuyển"));
    }

    @Test
    void terminalApplicationCannotBeChanged() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Không còn phù hợp");
        assertThrows(BadRequestException.class,
                () -> service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null));
        assertEquals(ApplicationStatus.REJECTED, app.getStatus());
    }

    @Test
    void rejectFromScreeningSetsResultAndLeavesInterviewUntouched() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Không còn phù hợp");

        assertEquals(EventState.NONE, app.getEvents().get(2).getState());
        assertEquals(EventState.CURRENT, app.getEvents().get(3).getState());
        assertEquals("Không còn phù hợp", app.getEvents().get(3).getNote());
    }

    @Test
    void sameStatusIsNoOp() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.SUBMITTED, employer, null);
        assertEquals(ApplicationStatus.SUBMITTED, app.getStatus());
        assertEquals(EventState.CURRENT, app.getEvents().get(0).getState());
    }

    @Test
    void employerCannotSetCandidateOnlyStatuses() {
        newApp();
        assertThrows(BadRequestException.class, () -> service.updateStatus(500L, ApplicationStatus.WITHDRAWN, employer, null));
        assertThrows(BadRequestException.class, () -> service.updateStatus(500L, ApplicationStatus.ACCEPTED, employer, null));
    }

    @Test
    void interviewerCannotViewApplicationWithoutAssignedInterview() {
        Application app = newApp();
        User interviewer = user(21, Role.EMPLOYER);
        interviewer.setStatus(UserStatus.ACTIVE);
        interviewer.setEmailVerified(true);
        interviewer.setCompany(company);
        interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        doNothing().when(userService).assertCanViewCandidates(interviewer);
        when(interviewRepository.existsByApplicationIdAndInterviewerUserId(500L, 21L)).thenReturn(false);

        assertThrows(BadRequestException.class, () -> service.findByIdForCompanyView(500L, interviewer));
        verify(interviewRepository).existsByApplicationIdAndInterviewerUserId(500L, 21L);
    }

    @Test
    void interviewerCanViewApplicationWithAssignedInterview() {
        Application app = newApp();
        User interviewer = user(22, Role.EMPLOYER);
        interviewer.setStatus(UserStatus.ACTIVE);
        interviewer.setEmailVerified(true);
        interviewer.setCompany(company);
        interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        doNothing().when(userService).assertCanViewCandidates(interviewer);
        when(interviewRepository.existsByApplicationIdAndInterviewerUserId(500L, 22L)).thenReturn(true);

        assertSame(app, service.findByIdForCompanyView(500L, interviewer));
    }

    @Test
    void interviewerCanReadInterviewHistoryButCannotUseManagePath() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.INTERVIEW);
        User interviewer = user(21, Role.EMPLOYER);
        interviewer.setStatus(UserStatus.ACTIVE);
        interviewer.setEmailVerified(true);
        interviewer.setCompany(company);
        interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        Interview round1 = new Interview();
        round1.setId(901L);
        round1.setApplication(app);
        round1.setRoundNumber(1);
        round1.setStatus(InterviewStatus.COMPLETED);
        round1.setInterviewerUser(interviewer);
        round1.setScheduledAt(LocalDateTime.now().minusDays(1));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app)).thenReturn(List.of(round1));

        doNothing().when(userService).assertCanViewInterviews(interviewer);
        assertEquals(List.of(round1), service.interviewsOf(500L, interviewer));
    }

    @Test
    void employerOfAnotherCompanyIsDenied() {
        Application app = newApp();
        User otherEmployer = employer(21, otherCompany, UserStatus.ACTIVE);
        assertThrows(BadRequestException.class,
                () -> service.findByIdForCompanyView(500L, otherEmployer));
        assertThrows(BadRequestException.class,
                () -> service.updateStatus(500L, ApplicationStatus.SCREENING, otherEmployer, null));
        assertEquals(ApplicationStatus.SUBMITTED, app.getStatus());
    }

    @Test
    void unknownApplicationIsReported() {
        when(applicationRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(BadRequestException.class, () -> service.updateStatus(999L, ApplicationStatus.SCREENING, employer, null));
    }

    /* ---------------- ứng viên: rút đơn / nhận offer ---------------- */

    @Test
    void candidateCanWithdrawOpenApplication() {
        Application app = newApp();
        service.withdraw(500L, candidate);
        assertEquals(ApplicationStatus.WITHDRAWN, app.getStatus());
        assertEquals("Ứng viên đã rút đơn ứng tuyển", app.getEvents().get(3).getNote());
    }

    @Test
    void withdrawingAnOfferIsRecordedAsDecline() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        service.markInterviewScheduled(500L, employer);
        attachPendingOffer(app);
        service.markOfferSent(500L, employer);

        service.withdraw(500L, candidate);

        assertEquals(ApplicationStatus.WITHDRAWN, app.getStatus());
        assertEquals(4, app.getEvents().size(), "timeline canonical giữ một mốc kết quả");
        assertEquals(EventState.CURRENT, app.getEvents().get(3).getState());
        assertEquals("Ứng viên đã từ chối offer.", app.getEvents().get(3).getNote());
    }

    @Test
    void candidateCanAcceptOnlyAnOffer() {
        Application app = newApp();
        assertThrows(BadRequestException.class, () -> service.acceptOffer(500L, candidate));

        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        service.markInterviewScheduled(500L, employer);
        attachPendingOffer(app);
        service.markOfferSent(500L, employer);
        service.acceptOffer(500L, candidate);

        assertEquals(ApplicationStatus.ACCEPTED, app.getStatus());
        assertTrue(app.getStatus().isTerminal());
    }

    @Test
    void candidateCannotTouchSomeoneElsesApplication() {
        Application app = newApp();
        User stranger = user(11, Role.CANDIDATE);
        assertThrows(BadRequestException.class, () -> service.withdraw(500L, stranger));
        assertThrows(BadRequestException.class, () -> service.acceptOffer(500L, stranger));
        assertEquals(ApplicationStatus.SUBMITTED, app.getStatus());
    }

    @Test
    void cannotWithdrawTwice() {
        newApp();
        service.withdraw(500L, candidate);
        assertThrows(BadRequestException.class, () -> service.withdraw(500L, candidate));
    }

    /* ---------------- lọc đơn của công ty ---------------- */

    @Test
    void ofCompanyFiltersByJobAndStatus() {
        Application a1 = newApp();
        Job job2 = job(101, company, JobStatus.ACTIVE);
        when(jobRepository.findByIdForUpdate(101L)).thenReturn(Optional.of(job2));
        Application a2 = service.apply(job2, candidate, null);
        a2.setStatus(ApplicationStatus.SCREENING);
        when(applicationRepository.findByJobCompanyIdOrderByAppliedAtDesc(1L)).thenReturn(List.of(a2, a1));

        assertEquals(2, service.ofCompany(employer, null, null).size());
        assertEquals(List.of(a1), service.ofCompany(employer, 100L, null));
        assertEquals(List.of(a2), service.ofCompany(employer, null, ApplicationStatus.SCREENING));
        assertTrue(service.ofCompany(employer, 100L, ApplicationStatus.SCREENING).isEmpty());
    }

    @Test
    void expiredOfferClosesOfferAndApplication() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = new Offer();
        offer.setId(701L);
        offer.setApplication(app);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        app.setOffer(offer);
        when(offerRepository.findByApplicationIdForUpdate(500L)).thenReturn(Optional.of(offer));

        service.expireOfferApplication(app, "Offer đã hết hạn phản hồi.");

        assertEquals(OfferStatus.EXPIRED, offer.getStatus());
        assertEquals(ApplicationStatus.REJECTED, app.getStatus());
        assertEquals("Offer đã hết hạn phản hồi.", app.getRejectionReason());
    }

    @Test
    void rejectingApplicationCancelsScheduledInterview() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.SCREENING);
        Interview interview = new Interview();
        interview.setId(77L);
        interview.setApplication(app);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        app.setInterview(interview);
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app)).thenReturn(List.of(interview));

        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Kinh nghiệm chưa phù hợp");

        assertEquals(InterviewStatus.CANCELLED, interview.getStatus());
        assertEquals("Kinh nghiệm chưa phù hợp", interview.getResult());
    }

    @Test
    void rejectingApplicationCancelsAllOpenInterviewRounds() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.INTERVIEW);
        Interview round1 = new Interview();
        round1.setId(71L);
        round1.setApplication(app);
        round1.setRoundNumber(1);
        round1.setStatus(InterviewStatus.CONFIRMED);
        round1.setScheduledAt(LocalDateTime.now().plusDays(1));
        Interview round2 = new Interview();
        round2.setId(72L);
        round2.setApplication(app);
        round2.setRoundNumber(2);
        round2.setStatus(InterviewStatus.SCHEDULED);
        round2.setScheduledAt(LocalDateTime.now().plusDays(2));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app))
                .thenReturn(List.of(round1, round2));

        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Vị trí đã đủ người");

        assertEquals(InterviewStatus.CANCELLED, round1.getStatus());
        assertEquals(InterviewStatus.CANCELLED, round2.getStatus());
    }

    @Test
    void headcountClosesJobAndRejectsRemainingApplications() {
        Application accepted = newApp();
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        Application waiting = new Application();
        waiting.setId(501L);
        waiting.setJob(job);
        waiting.setCandidate(user(12, Role.CANDIDATE));
        waiting.setStatus(ApplicationStatus.SCREENING);
        waiting.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn", EventState.CURRENT, LocalDateTime.now()));
        job.setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(accepted, waiting));

        service.reconcileHeadcount(job);

        assertEquals(JobStatus.CLOSED, job.getStatus());
        assertEquals(ApplicationStatus.REJECTED, waiting.getStatus());
        assertNotNull(waiting.getRejectionReason());
    }

    @Test
    void headcountClosesPendingApprovalJobToo() {
        Application accepted = newApp();
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        Application waiting = new Application();
        waiting.setId(502L);
        waiting.setJob(job);
        waiting.setCandidate(user(13, Role.CANDIDATE));
        waiting.setStatus(ApplicationStatus.SCREENING);
        job.setStatus(JobStatus.PENDING_APPROVAL);
        job.setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(accepted, waiting));

        service.reconcileHeadcount(job);

        assertEquals(JobStatus.CLOSED, job.getStatus());
        assertEquals(ApplicationStatus.REJECTED, waiting.getStatus());
    }

    @Test
    void headcountClosesExpiredJobWhenCapacityIsReached() {
        Application accepted = newApp();
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        job.setStatus(JobStatus.EXPIRED);
        job.setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(accepted));

        service.reconcileHeadcount(job);

        assertEquals(JobStatus.CLOSED, job.getStatus());
    }

    @Test
    void acceptingOfferWhenHeadcountIsAlreadyFullClosesOfferInsteadOfOverfilling() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        service.markInterviewScheduled(500L, employer);
        attachPendingOffer(app);
        service.markOfferSent(500L, employer);
        job.setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);

        boolean accepted = service.acceptOffer(500L, candidate);

        assertFalse(accepted);
        assertEquals(ApplicationStatus.REJECTED, app.getStatus());
        assertEquals(OfferStatus.CANCELLED, app.getOffer().getStatus());
    }

    /** Dữ liệu cũ (trước khi sửa) có thể có thêm mốc thừa — logic mới vẫn phải chạy không lỗi. */
    @Test
    void legacyTimelineWithExtraEventStillWorks() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        app.getEvents().get(3).setState(EventState.NONE);
        app.addEvent(new ApplicationEvent("Đề nghị làm việc", EventState.CURRENT, LocalDateTime.now()));
        attachPendingOffer(app);
        assertDoesNotThrow(() -> service.acceptOffer(500L, candidate));
        assertEquals(ApplicationStatus.ACCEPTED, app.getStatus());
    }

    @Test
    void interviewerDashboardCountsAndRecentApplicationsAreScopedToAssignedRounds() {
        User interviewer = employer(30L, company, UserStatus.ACTIVE);
        interviewer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        when(applicationRepository.countAssignedToInterviewer(1L, 30L)).thenReturn(2L);
        when(applicationRepository.countAssignedToInterviewerAndStatusIn(eq(1L), eq(30L), any())).thenReturn(1L);
        Application assigned = newApp();
        when(applicationRepository.findTop5AssignedToInterviewer(eq(1L), eq(30L), any())).thenReturn(List.of(assigned));
        doNothing().when(userService).assertCanViewCandidates(interviewer);

        assertEquals(2L, service.countForDashboard(interviewer));
        assertEquals(1L, service.countNewForDashboard(interviewer));
        assertEquals(List.of(assigned), service.recentForDashboard(interviewer));
        verify(applicationRepository).findTop5AssignedToInterviewer(eq(1L), eq(30L), any());
    }

    @Test
    void explicitJobCloseRejectsOpenPipelineAndCancelsOfferAndInterview() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.INTERVIEW);
        Interview interview = new Interview();
        interview.setId(90L);
        interview.setApplication(app);
        interview.setStatus(InterviewStatus.SCHEDULED);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        app.setInterview(interview);
        Offer offer = new Offer();
        offer.setId(702L);
        offer.setApplication(app);
        offer.setStatus(OfferStatus.PENDING);
        app.setOffer(offer);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(app));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app)).thenReturn(List.of(interview));

        int closed = service.closeOpenPipelineForJob(job, "Job đã được đóng.", employer);

        assertEquals(1, closed);
        assertEquals(ApplicationStatus.REJECTED, app.getStatus());
        assertEquals(OfferStatus.CANCELLED, offer.getStatus());
        assertEquals(InterviewStatus.CANCELLED, interview.getStatus());
    }

    @Test
    void expiredJobKeepsOpenPipelineAndOnlyNotifiesCandidate() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.INTERVIEW);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(app));

        int notified = service.notifyExpiredPipeline(job);

        assertEquals(1, notified);
        assertEquals(ApplicationStatus.INTERVIEW, app.getStatus());
        verify(notificationService).notify(eq(candidate), eq(NotificationType.JOB_MODERATION), anyString(), contains("vẫn được tiếp tục"), eq("/candidate/applications"));
    }

    @Test
    void withdrawOfferUsesCanonicalDeclinePath() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        attachPendingOffer(app);

        service.withdraw(500L, candidate);

        assertEquals(ApplicationStatus.WITHDRAWN, app.getStatus());
        assertEquals(OfferStatus.DECLINED, app.getOffer().getStatus());
    }

    @Test
    void declineOfferNotifiesRecruiterAndIsLabelledSeparatelyFromWithdraw() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        attachPendingOffer(app);
        when(userService.recruitmentNotificationRecipient(any(), any())).thenReturn(employer);

        assertTrue(service.declineOffer(700L, candidate));

        verify(notificationService).notify(eq(employer), eq(NotificationType.OFFER),
                eq("Ứng viên đã từ chối offer"), contains("từ chối"), contains("/employer/candidates"));
        assertTrue(app.isOfferDeclined());
        assertEquals("Đã từ chối offer", app.getStatusLabel());
    }

    @Test
    void plainWithdrawKeepsWithdrawnLabel() {
        Application app = newApp();
        service.withdraw(500L, candidate);
        assertFalse(app.isOfferDeclined());
        assertEquals(ApplicationStatus.WITHDRAWN.getLabel(), app.getStatusLabel());
    }

    @Test
    void declineOfferLocksJobBeforeOffer() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        attachPendingOffer(app);
        clearInvocations(jobRepository, offerRepository);
        org.mockito.InOrder order = inOrder(jobRepository, offerRepository);

        assertTrue(service.declineOffer(700L, candidate));

        order.verify(jobRepository).findByIdForUpdate(100L);
        order.verify(offerRepository).findByApplicationIdForUpdate(500L);
        assertEquals(ApplicationStatus.WITHDRAWN, app.getStatus());
        assertEquals(OfferStatus.DECLINED, app.getOffer().getStatus());
    }

    @Test
    void acceptOfferLocksJobBeforeOffer() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        attachPendingOffer(app);
        clearInvocations(jobRepository, offerRepository);
        org.mockito.InOrder order = inOrder(jobRepository, offerRepository);

        service.acceptOffer(500L, candidate, 700L);

        order.verify(jobRepository).findByIdForUpdate(100L);
        order.verify(offerRepository).findByApplicationIdForUpdate(500L);
    }

    private void attachPendingOffer(Application app) {
        Offer offer = new Offer();
        offer.setId(700L);
        offer.setApplication(app);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(LocalDateTime.now().plusDays(3));
        app.setOffer(offer);
        when(offerRepository.findById(offer.getId())).thenReturn(Optional.of(offer));
        when(offerRepository.findByApplicationId(app.getId())).thenReturn(Optional.of(offer));
        when(offerRepository.findByApplicationIdForUpdate(app.getId())).thenReturn(Optional.of(offer));
    }

    @Test
    void updateStatusRefusesInterviewAndOfferDirectly() {
        newApp();
        service.updateStatus(500L, ApplicationStatus.SCREENING, employer, null);
        assertThrows(BadRequestException.class, () -> service.updateStatus(500L, ApplicationStatus.INTERVIEW, employer, null));
        assertThrows(BadRequestException.class, () -> service.updateStatus(500L, ApplicationStatus.OFFER, employer, null));
    }

    @Test
    void acceptOfferWithoutOfferRecordIsRejected() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        assertThrows(BadRequestException.class, () -> service.acceptOffer(500L, candidate));
        assertEquals(ApplicationStatus.OFFER, app.getStatus());
    }

    @Test
    void rejectFromSubmittedDoesNotMarkLaterStagesDone() {
        Application app = newApp();
        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Không phù hợp");
        assertNotEquals(EventState.DONE, app.getEvents().get(1).getState(), "bước xem hồ sơ chưa diễn ra");
        assertNotEquals(EventState.DONE, app.getEvents().get(2).getState(), "bước phỏng vấn chưa diễn ra");
        assertEquals(EventState.CURRENT, app.getEvents().get(3).getState());
    }

    @Test
    void closingApplicationNotifiesAssignedInterviewerOfCancelledRound() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.INTERVIEW);
        User assigned = employer(23, company, UserStatus.ACTIVE);
        Interview round = new Interview();
        round.setId(91L);
        round.setApplication(app);
        round.setRoundNumber(1);
        round.setStatus(InterviewStatus.SCHEDULED);
        round.setScheduledAt(LocalDateTime.now().plusDays(1));
        round.setInterviewerUser(assigned);
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app)).thenReturn(List.of(round));

        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Không phù hợp");

        assertEquals(InterviewStatus.CANCELLED, round.getStatus());
        verify(notificationService).notify(eq(assigned), eq(NotificationType.INTERVIEW), anyString(), contains("đã bị huỷ"), anyString());
    }

    @Test
    void employerStatusChangeLocksJobBeforeOffer() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        List<String> locks = recordLockOrder(offer);

        service.updateStatus(500L, ApplicationStatus.REJECTED, employer, "Rút offer");

        assertEquals(List.of("job", "offer"), locks);
        assertEquals(OfferStatus.CANCELLED, app.getOffer().getStatus());
    }

    @Test
    void overdueOfferIsExpiredWithJobLockedFirst() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        when(offerRepository.findById(700L)).thenReturn(Optional.of(offer));
        List<String> locks = recordLockOrder(offer);

        assertTrue(service.expireOverdueOffer(700L));

        assertEquals("job", locks.get(0), "Job phải được khóa trước Offer");
        assertEquals("offer", locks.get(1));
        assertEquals(OfferStatus.EXPIRED, offer.getStatus());
        assertEquals(ApplicationStatus.REJECTED, app.getStatus());
    }

    @Test
    void overdueOfferThatIsStillValidIsLeftAlone() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        when(offerRepository.findById(700L)).thenReturn(Optional.of(offer));

        assertFalse(service.expireOverdueOffer(700L));
        assertEquals(OfferStatus.PENDING, offer.getStatus());
        assertEquals(ApplicationStatus.OFFER, app.getStatus());
    }

    /* ---------------- nhắc hạn offer ---------------- */

    @Test
    void offerNearExpiryIsRemindedOnceWithJobLockedFirst() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().plusHours(5));
        List<String> locks = recordLockOrder(offer);

        assertTrue(service.remindOfferNearExpiry(700L, 24));

        assertEquals(List.of("job", "offer"), locks, "Job phải được khóa trước Offer");
        assertNotNull(offer.getReminderSentAt());
        verify(notificationService, times(1)).notify(eq(candidate), eq(NotificationType.OFFER),
                anyString(), contains("sẽ hết hạn"), eq("/candidate/applications"));
        // Offer vẫn còn hiệu lực: nhắc không được đổi trạng thái offer hay đơn.
        assertEquals(OfferStatus.PENDING, offer.getStatus());
        assertEquals(ApplicationStatus.OFFER, app.getStatus());

        // Lần quét sau không được nhắc trùng.
        assertFalse(service.remindOfferNearExpiry(700L, 24));
        verify(notificationService, times(1)).notify(eq(candidate), eq(NotificationType.OFFER),
                anyString(), anyString(), anyString());
    }

    @Test
    void offerFarFromExpiryIsNotReminded() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().plusDays(3));

        assertFalse(service.remindOfferNearExpiry(700L, 24));
        assertNull(offer.getReminderSentAt());
        verify(notificationService, never()).notify(any(), eq(NotificationType.OFFER), anyString(), anyString(), anyString());
    }

    @Test
    void alreadyExpiredOfferIsNotRemindedAndLeftForExpiryJob() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().minusMinutes(1));

        assertFalse(service.remindOfferNearExpiry(700L, 24));
        assertNull(offer.getReminderSentAt());
        assertEquals(OfferStatus.PENDING, offer.getStatus());
    }

    @Test
    void respondedOfferIsNeverReminded() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.OFFER);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().plusHours(5));
        offer.setStatus(OfferStatus.DECLINED);

        assertFalse(service.remindOfferNearExpiry(700L, 24));
        verify(notificationService, never()).notify(any(), eq(NotificationType.OFFER), anyString(), anyString(), anyString());
    }

    @Test
    void offerWhoseApplicationIsNoLongerInOfferStepIsNotReminded() {
        Application app = newApp();
        app.setStatus(ApplicationStatus.REJECTED);
        Offer offer = attachPendingOfferReturn(app);
        offer.setExpiresAt(LocalDateTime.now().plusHours(5));

        assertFalse(service.remindOfferNearExpiry(700L, 24));
        assertNull(offer.getReminderSentAt());
    }

    /* ---------------- đối soát headcount theo job id ---------------- */

    @Test
    void reconcileByJobIdUsesSameHeadcountRuleAsReconcile() {
        Application accepted = newApp();
        accepted.setStatus(ApplicationStatus.ACCEPTED);
        Application waiting = new Application();
        waiting.setId(503L);
        waiting.setJob(job);
        waiting.setCandidate(user(14, Role.CANDIDATE));
        waiting.setStatus(ApplicationStatus.SCREENING);
        job.setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(applicationRepository.findByJobIdOrderByAppliedAtAsc(100L)).thenReturn(List.of(accepted, waiting));

        service.reconcileHeadcountByJobId(100L);

        verify(jobRepository, atLeastOnce()).findByIdForUpdate(100L);
        assertEquals(JobStatus.CLOSED, job.getStatus());
        assertEquals(ApplicationStatus.REJECTED, waiting.getStatus());
    }

    @Test
    void reconcileByJobIdLeavesJobAloneWhenHeadcountNotReached() {
        job.setQuantity(2);
        when(applicationRepository.countByJobIdAndStatus(100L, ApplicationStatus.ACCEPTED)).thenReturn(1L);

        service.reconcileHeadcountByJobId(100L);

        assertEquals(JobStatus.ACTIVE, job.getStatus());
    }

    @Test
    void reconcileByJobIdIgnoresMissingJob() {
        when(jobRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.reconcileHeadcountByJobId(999L));
        assertDoesNotThrow(() -> service.reconcileHeadcountByJobId(null));
    }

    /** Ghi lại thứ tự khóa thực tế của Job và Offer (chỉ các lần khóa sau thời điểm gọi hàm này). */
    private List<String> recordLockOrder(Offer offer) {
        List<String> locks = new java.util.ArrayList<>();
        when(jobRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> { locks.add("job"); return Optional.of(job); });
        when(offerRepository.findByApplicationIdForUpdate(anyLong())).thenAnswer(inv -> { locks.add("offer"); return Optional.of(offer); });
        return locks;
    }

    private Offer attachPendingOfferReturn(Application app) {
        attachPendingOffer(app);
        return app.getOffer();
    }
    @Test
    void lockingCandidateClosesOpenPipelinesCancelsOffersAndInterviewsAndNotifiesRecruitment() {
        Application screening = newApp();
        screening.setStatus(ApplicationStatus.SCREENING);
        Job screeningJob = job(100, company, JobStatus.ACTIVE);
        screeningJob.setCreatedBy(employer);
        screening.setJob(screeningJob);

        Interview interview = new Interview();
        interview.setId(801L);
        interview.setApplication(screening);
        interview.setRoundNumber(1);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        interview.setDurationMinutes(60);
        interview.setStatus(InterviewStatus.CONFIRMED);
        User interviewer = employer(31L, company, UserStatus.ACTIVE);
        interview.setInterviewerUser(interviewer);
        screening.getEvents().clear();
        screening.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn ứng tuyển", EventState.DONE, LocalDateTime.now().minusDays(2)));
        screening.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SCREENING, "Nhà tuyển dụng xem hồ sơ", EventState.CURRENT, LocalDateTime.now().minusDays(1)));
        screening.addEvent(new ApplicationEvent(ApplicationEvent.CODE_INTERVIEW, "Phỏng vấn", EventState.NONE, null));
        screening.addEvent(new ApplicationEvent(ApplicationEvent.CODE_RESULT, "Kết quả cuối cùng", EventState.NONE, null));

        Application offerApp = new Application();
        offerApp.setId(600L);
        offerApp.setJob(screeningJob);
        offerApp.setCandidate(candidate);
        offerApp.setStatus(ApplicationStatus.OFFER);
        offerApp.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn ứng tuyển", EventState.DONE, LocalDateTime.now().minusDays(4)));
        offerApp.addEvent(new ApplicationEvent(ApplicationEvent.CODE_SCREENING, "Nhà tuyển dụng xem hồ sơ", EventState.DONE, LocalDateTime.now().minusDays(3)));
        offerApp.addEvent(new ApplicationEvent(ApplicationEvent.CODE_INTERVIEW, "Phỏng vấn", EventState.DONE, LocalDateTime.now().minusDays(2)));
        offerApp.addEvent(new ApplicationEvent(ApplicationEvent.CODE_RESULT, "Kết quả cuối cùng", EventState.CURRENT, LocalDateTime.now().minusDays(1)));
        Offer pending = new Offer();
        pending.setId(601L);
        pending.setApplication(offerApp);
        pending.setStatus(OfferStatus.PENDING);
        pending.setSalary(25);
        pending.setStartDate(LocalDate.now().plusDays(10));
        pending.setExpiresAt(LocalDateTime.now().plusDays(2));
        offerApp.setOffer(pending);

        when(applicationRepository.findOpenByCandidateId(eq(candidate.getId()), anyCollection()))
                .thenReturn(List.of(screening, offerApp));
        when(jobRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(screeningJob));
        when(applicationRepository.findByIdForUpdate(500L)).thenReturn(Optional.of(screening));
        when(applicationRepository.findByIdForUpdate(600L)).thenReturn(Optional.of(offerApp));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(screening)).thenReturn(List.of(interview));
        when(offerRepository.findByApplicationIdForUpdate(600L)).thenReturn(Optional.of(pending));
        when(userService.findByIdOrNull(999L)).thenReturn(employer);
        when(userService.recruitmentNotificationRecipient(company, employer)).thenReturn(employer);

        service.handleCandidateAccountLocked(new CandidateAccountLockedEvent(candidate.getId(), 999L));

        assertEquals(ApplicationStatus.REJECTED, screening.getStatus());
        assertEquals(InterviewStatus.CANCELLED, interview.getStatus());
        assertEquals(ApplicationStatus.REJECTED, offerApp.getStatus());
        assertEquals(OfferStatus.CANCELLED, pending.getStatus());
        verify(notificationService, atLeastOnce()).notify(eq(employer), any(), contains("Ứng viên bị khoá tài khoản"), anyString(), contains("/employer/candidates?jobId=100"));
        verify(notificationService).notify(eq(interviewer), eq(NotificationType.INTERVIEW), contains("Lịch phỏng vấn đã bị huỷ"), anyString(), contains("/employer/candidates"));
    }

    @Test
    void lockingCandidateLeavesAlreadyTerminalApplicationsUntouched() {
        Application rejected = new Application();
        rejected.setId(610L);
        rejected.setJob(job);
        rejected.setCandidate(candidate);
        rejected.setStatus(ApplicationStatus.REJECTED);

        when(applicationRepository.findOpenByCandidateId(eq(candidate.getId()), anyCollection())).thenReturn(List.of());

        service.handleCandidateAccountLocked(new CandidateAccountLockedEvent(candidate.getId(), 999L));

        assertEquals(ApplicationStatus.REJECTED, rejected.getStatus());
        verify(applicationRepository, never()).findByIdForUpdate(610L);
    }



}
