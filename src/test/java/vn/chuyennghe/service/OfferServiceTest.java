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
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.CapacityExceededException;
import vn.chuyennghe.common.exception.CapacityWarningConfirmationRequiredException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IOfferRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OfferServiceTest {

    @Mock IOfferRepository offerRepository;
    @Mock IInterviewRepository interviewRepository;
    @Mock IApplicationRepository applicationRepository;
    @Mock IJobRepository jobRepository;
    @Mock ICandidateEvaluationRepository evaluationRepository;
    @Mock ApplicationService applicationService;
    @Mock NotificationService notificationService;
    @Mock AuditLogService auditLogService;
    @Mock UserService userService;
    @Spy Clock clock = Clock.systemDefaultZone();
    @InjectMocks OfferService service;

    Company company;
    User employer;
    User candidate;
    Application application;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        candidate = user(30, Role.CANDIDATE);
        application = new Application();
        application.setId(100L);
        application.setCandidate(candidate);
        application.setJob(job(50, company, JobStatus.ACTIVE));
        application.getJob().setCreatedBy(employer);
        doNothing().when(userService).assertCanManageCompany(employer);
        when(applicationRepository.findById(100L)).thenReturn(Optional.of(application));
        when(applicationRepository.findJobIdByApplicationId(100L)).thenReturn(Optional.of(50L));
        when(jobRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(application.getJob()));
        when(jobRepository.findById(50L)).thenReturn(Optional.of(application.getJob()));
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(0L);
        when(offerRepository.countByJobIdAndStatus(50L, OfferStatus.PENDING)).thenReturn(0L);
        when(offerRepository.findByApplication(application)).thenReturn(Optional.empty());
        Interview completedInterview = new Interview();
        completedInterview.setId(88L);
        completedInterview.setApplication(application);
        completedInterview.setRoundNumber(1);
        completedInterview.setScheduledAt(LocalDateTime.now().plusDays(1));
        completedInterview.setStatus(InterviewStatus.COMPLETED);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application)).thenReturn(Optional.of(completedInterview));
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.NO_HIRE)).thenReturn(0L);
        when(offerRepository.save(any(Offer.class))).thenAnswer(inv -> {
            Offer saved = inv.getArgument(0);
            saved.setId(5L);
            return saved;
        });
        when(applicationService.acceptOffer(anyLong(), any(User.class), anyLong())).thenReturn(true);
    }

    @Test
    void offerOnlyAllowedAfterInterview() {
        application.setStatus(ApplicationStatus.SCREENING);
        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 20, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                "BHXH", "Full-time", null, employer));
    }

    @Test
    void offerCannotBeCreatedWhileLatestInterviewIsScheduled() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Interview scheduled = new Interview();
        scheduled.setId(89L);
        scheduled.setApplication(application);
        scheduled.setRoundNumber(1);
        scheduled.setScheduledAt(LocalDateTime.now().plusDays(1));
        scheduled.setStatus(InterviewStatus.SCHEDULED);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application))
                .thenReturn(Optional.of(scheduled));

        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
        verify(applicationService, never()).markOfferSent(anyLong(), any(User.class));
    }

    @Test
    void createOfferAdvancesApplicationAndNotifiesCandidate() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        Offer offer = service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                "BHXH", "Full-time", "Welcome", employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
        assertSame(application, offer.getApplication());
        verify(applicationService).markOfferSent(100L, employer);
        verify(notificationService).offer(eq(application), contains("25"));
        verify(auditLogService).record(eq(employer), eq("CREATE_OFFER"), eq("OFFER"), anyLong(),
                eq(ApplicationStatus.INTERVIEW.name()), eq(ApplicationStatus.OFFER.name()), anyString());
    }

    @Test
    void serviceEnforcesOfferSalaryRange() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        for (int invalid : new int[]{0, 10001}) {
            vn.chuyennghe.common.exception.FieldValidationException error = assertThrows(
                    vn.chuyennghe.common.exception.FieldValidationException.class,
                    () -> service.createAndAdvance(100L, 1L, invalid, LocalDate.now().plusDays(10),
                            LocalDateTime.now().plusDays(2), null, "Full-time", null, employer));
            assertEquals("salary", error.getField());
        }
    }

    @Test
    void serviceAcceptsOfferSalaryRangeBoundaries() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        assertEquals(1, service.createAndAdvance(100L, 1L, 1, LocalDate.now().plusDays(10),
                LocalDateTime.now().plusDays(2), null, "Full-time", null, employer).getSalary());
        assertEquals(10000, service.createAndAdvance(100L, 1L, 10000, LocalDate.now().plusDays(10),
                LocalDateTime.now().plusDays(2), null, "Full-time", null, employer).getSalary());
    }

    @Test
    void offerRequiresAtLeastOneScorecardForLatestCompletedRound() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(0L);

        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
        verify(applicationService, never()).markOfferSent(anyLong(), any(User.class));
    }

    @Test
    void multiplePendingOffersRequireExplicitCapacityWarningConfirmation() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setQuantity(3);
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(offerRepository.countByJobIdAndStatus(50L, OfferStatus.PENDING)).thenReturn(2L);

        assertThrows(CapacityWarningConfirmationRequiredException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
        verify(applicationService, never()).markOfferSent(anyLong(), any(User.class));
    }

    @Test
    void multiplePendingOffersCanProceedAfterExplicitConfirmation() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setQuantity(3);
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(offerRepository.countByJobIdAndStatus(50L, OfferStatus.PENDING)).thenReturn(2L);

        Offer offer = service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer, true);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
        verify(offerRepository).save(any(Offer.class));
        verify(applicationService).markOfferSent(100L, employer);
    }

    @Test
    void acceptedHeadcountBlocksNewOfferEvenWhenPendingOffersExist() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setQuantity(2);
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(2L);
        when(offerRepository.countByJobIdAndStatus(50L, OfferStatus.PENDING)).thenReturn(3L);

        assertThrows(CapacityExceededException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void capacityInfoCalculatesWarningAndRemainingSlots() {
        application.getJob().setQuantity(3);
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(offerRepository.countByJobIdAndStatus(50L, OfferStatus.PENDING)).thenReturn(2L);

        var info = service.getCapacityInfo(100L);

        assertEquals(3, info.quantity());
        assertEquals(1L, info.acceptedCount());
        assertEquals(2L, info.pendingOfferCount());
        assertEquals(2L, info.availableSlots());
        assertTrue(info.warningForNewOffer());
        assertFalse(info.blocked());
    }

    @Test
    void fullHeadcountPreventsCreatingAnotherOfferAndClosesCurrentApplication() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setQuantity(1);
        when(applicationRepository.countByJobIdAndStatus(50L, ApplicationStatus.ACCEPTED)).thenReturn(1L);

        CapacityExceededException ex = assertThrows(CapacityExceededException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));

        assertTrue(ex.getMessage().contains("đủ số lượng"));
        assertEquals(JobStatus.CLOSED, application.getJob().getStatus());
        verify(applicationService).closeApplicationForHeadcount(application, application.getJob(), employer);
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void foreignCandidateCannotAcceptOffer() {
        Offer offer = new Offer();
        offer.setId(5L);
        offer.setApplication(application);
        offer.setStatus(OfferStatus.PENDING);
        when(offerRepository.findById(5L)).thenReturn(Optional.of(offer));

        User stranger = user(999, Role.CANDIDATE);
        assertThrows(BadRequestException.class, () -> service.accept(5L, stranger));
    }

    @Test
    void acceptKeepsOfferOpenOnlyWhenApplicationServiceReportsSuccess() {
        Offer offer = new Offer();
        offer.setId(7L);
        offer.setApplication(application);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(LocalDateTime.now().plusDays(1));
        when(offerRepository.findById(7L)).thenReturn(Optional.of(offer));
        when(applicationService.acceptOffer(100L, candidate, 7L)).thenReturn(false);

        assertFalse(service.accept(7L, candidate));
        assertEquals(OfferStatus.PENDING, offer.getStatus());
    }

    @Test
    void expiredOfferCannotBeAccepted() {
        Offer offer = new Offer();
        offer.setId(6L);
        offer.setApplication(application);
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(offerRepository.findById(6L)).thenReturn(Optional.of(offer));

        when(applicationService.acceptOffer(100L, candidate, 6L)).thenReturn(false);
        assertFalse(service.accept(6L, candidate));
        verify(applicationService).acceptOffer(100L, candidate, 6L);
    }

    @Test
    void existingPipelineCanReceiveOfferWhenJobExpired() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setStatus(JobStatus.EXPIRED);

        Offer offer = service.createAndAdvance(100L, 1L, 25,
                LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
        verify(applicationService).markOfferSent(100L, employer);
    }

    @Test
    void existingPipelineCanReceiveOfferWhenJobIsPendingApprovalAfterEdit() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setStatus(JobStatus.PENDING_APPROVAL);

        Offer offer = service.createAndAdvance(100L, 1L, 25,
                LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
    }

    @Test
    void existingPipelineCanReceiveOfferWhenJobWasRejectedAfterEdit() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setStatus(JobStatus.REJECTED);

        Offer offer = service.createAndAdvance(100L, 1L, 25,
                LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
    }

    @Test
    void closedJobCannotReceiveNewOffer() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.getJob().setStatus(JobStatus.CLOSED);

        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void offerCannotExpireAfterTheStartDate() {
        application.setStatus(ApplicationStatus.INTERVIEW);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(5), LocalDateTime.now().plusDays(8),
                null, "Full-time", null, employer));
        assertTrue(ex.getMessage().contains("ngày bắt đầu"));
        verify(offerRepository, never()).save(any(Offer.class));
        verify(applicationService, never()).markOfferSent(anyLong(), any(User.class));
    }

    @Test
    void offerMayExpireExactlyAtStartDateMidnight() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDate start = LocalDate.now().plusDays(5);

        Offer offer = service.createAndAdvance(100L, 1L, 25, start,
                start.atStartOfDay(), null, "Full-time", null, employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
    }

    @Test
    void offerCannotExpireOneMinuteAfterStartDateMidnight() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        LocalDate start = LocalDate.now().plusDays(5);
        assertThrows(BadRequestException.class, () -> service.createAndAdvance(100L, 1L, 25, start,
                start.atStartOfDay().plusMinutes(1), null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void offerRequiresAtLeastOneHireRecommendation() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(0L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        assertTrue(ex.getMessage().toUpperCase().contains("HIRE"));
        verify(offerRepository, never()).save(any(Offer.class));
        verify(applicationService, never()).markOfferSent(anyLong(), any(User.class));
    }

    @Test
    void offerIsExpiredAtExactExpiryTimestamp() {
        Offer offer = new Offer();
        offer.setStatus(OfferStatus.PENDING);
        LocalDateTime boundary = LocalDateTime.of(2026, 10, 2, 12, 0);
        offer.setExpiresAt(boundary);

        assertTrue(offer.isExpiredAt(boundary));
        assertFalse(offer.isExpiredAt(boundary.minusNanos(1)));
    }

    @Test
    void overdueOffersAreExpiredOneByOneThroughApplicationService() {
        Offer a = new Offer(); a.setId(1L); a.setApplication(application);
        Offer b = new Offer(); b.setId(2L); b.setApplication(application);
        when(offerRepository.findByStatusAndExpiresAtLessThanEqual(eq(OfferStatus.PENDING), any(LocalDateTime.class))).thenReturn(java.util.List.of(a, b));
        when(applicationService.expireOverdueOffer(1L)).thenReturn(true);
        when(applicationService.expireOverdueOffer(2L)).thenThrow(new IllegalStateException("boom"));

        assertEquals(1, service.expireOverdueOffers());
        verify(applicationService).expireOverdueOffer(1L);
        verify(applicationService).expireOverdueOffer(2L);
        // Scheduler không được tự sửa Offer: mọi thay đổi phải đi qua đường khóa Job -> Offer.
        assertEquals(OfferStatus.PENDING, a.getStatus());
    }
    @Test
    void reminderSweepRemindsEachOfferInOwnTransactionAndSurvivesFailures() {
        when(offerRepository.findIdsNeedingReminder(eq(OfferStatus.PENDING), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(java.util.List.of(1L, 2L, 3L));
        when(applicationService.remindOfferNearExpiry(1L, OfferService.REMINDER_HOURS_BEFORE)).thenReturn(true);
        when(applicationService.remindOfferNearExpiry(2L, OfferService.REMINDER_HOURS_BEFORE)).thenThrow(new IllegalStateException("boom"));
        when(applicationService.remindOfferNearExpiry(3L, OfferService.REMINDER_HOURS_BEFORE)).thenReturn(false);

        assertEquals(1, service.sendOfferReminders());

        verify(applicationService).remindOfferNearExpiry(1L, OfferService.REMINDER_HOURS_BEFORE);
        verify(applicationService).remindOfferNearExpiry(2L, OfferService.REMINDER_HOURS_BEFORE);
        verify(applicationService).remindOfferNearExpiry(3L, OfferService.REMINDER_HOURS_BEFORE);
    }

    @Test
    void reminderSweepLooksAheadExactlyTheReminderWindow() {
        when(offerRepository.findIdsNeedingReminder(any(), any(), any())).thenReturn(java.util.List.of());
        LocalDateTime before = LocalDateTime.now();

        assertEquals(0, service.sendOfferReminders());

        org.mockito.ArgumentCaptor<LocalDateTime> now = org.mockito.ArgumentCaptor.forClass(LocalDateTime.class);
        org.mockito.ArgumentCaptor<LocalDateTime> until = org.mockito.ArgumentCaptor.forClass(LocalDateTime.class);
        verify(offerRepository).findIdsNeedingReminder(eq(OfferStatus.PENDING), now.capture(), until.capture());
        assertEquals(OfferService.REMINDER_HOURS_BEFORE,
                java.time.Duration.between(now.getValue(), until.getValue()).toHours());
        assertFalse(now.getValue().isBefore(before.minusSeconds(1)));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void overdueOfferAtExactExpiryBoundaryIsSelected() {
        when(offerRepository.findByStatusAndExpiresAtLessThanEqual(eq(OfferStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(java.util.List.of());
        assertEquals(0, service.expireOverdueOffers());
        verify(offerRepository).findByStatusAndExpiresAtLessThanEqual(eq(OfferStatus.PENDING), any(LocalDateTime.class));
    }

    @Test
    void offerCannotBeCreatedWhenNoHireIsMajority() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(3L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.NO_HIRE)).thenReturn(2L);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));

        assertTrue(ex.getMessage().contains("HIRE"));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void offerCannotBeCreatedWhenHireAndNoHireAreTied() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(2L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.NO_HIRE)).thenReturn(1L);

        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void recruiterCannotOverrideAssignedInterviewerNoHireWithOwnHireVote() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        User interviewer = employer(40, company, UserStatus.ACTIVE);
        Interview interview = new Interview();
        interview.setId(88L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        interview.setStatus(InterviewStatus.COMPLETED);
        interview.setInterviewerUser(interviewer);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application))
                .thenReturn(Optional.of(interview));
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(2L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.NO_HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndEvaluatorIdAndRecommendation(88L, 40L, EvaluationRecommendation.HIRE)).thenReturn(0L);

        assertThrows(BadRequestException.class, () -> service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer));
        verify(offerRepository, never()).save(any(Offer.class));
    }

    @Test
    void offerIsAllowedWithMajorityHireAndAssignedInterviewerHire() {
        application.setStatus(ApplicationStatus.INTERVIEW);
        User interviewer = employer(40, company, UserStatus.ACTIVE);
        Interview interview = new Interview();
        interview.setId(88L);
        interview.setApplication(application);
        interview.setRoundNumber(1);
        interview.setScheduledAt(LocalDateTime.now().plusDays(1));
        interview.setStatus(InterviewStatus.COMPLETED);
        interview.setInterviewerUser(interviewer);
        when(interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(application))
                .thenReturn(Optional.of(interview));
        when(evaluationRepository.countByInterviewId(88L)).thenReturn(3L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.HIRE)).thenReturn(2L);
        when(evaluationRepository.countByInterviewIdAndRecommendation(88L, EvaluationRecommendation.NO_HIRE)).thenReturn(1L);
        when(evaluationRepository.countByInterviewIdAndEvaluatorIdAndRecommendation(88L, 40L, EvaluationRecommendation.HIRE)).thenReturn(1L);

        Offer offer = service.createAndAdvance(
                100L, 1L, 25, LocalDate.now().plusDays(10), LocalDateTime.now().plusDays(2),
                null, "Full-time", null, employer);

        assertEquals(OfferStatus.PENDING, offer.getStatus());
        verify(offerRepository).save(any(Offer.class));
    }

}
