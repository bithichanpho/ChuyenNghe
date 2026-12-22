package vn.chuyennghe.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.dto.request.CandidateEvaluationRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.IInterviewRepository;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static vn.chuyennghe.service.TestData.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CandidateEvaluationServiceTest {

    @Mock ICandidateEvaluationRepository repository;
    @Mock IApplicationRepository applicationRepository;
    @Mock IInterviewRepository interviewRepository;
    @Mock UserService userService;
    @Mock AuditLogService auditLogService;
    @org.mockito.Spy java.time.Clock clock = java.time.Clock.systemDefaultZone();
    @InjectMocks CandidateEvaluationService service;

    Company company;
    User employer;
    Application application;
    Interview round1;
    Interview round2;

    @BeforeEach
    void setUp() {
        company = company(1);
        employer = employer(20, company, UserStatus.ACTIVE);
        application = new Application();
        application.setId(100L);
        application.setStatus(ApplicationStatus.INTERVIEW);
        application.setJob(job(50, company, JobStatus.ACTIVE));
        application.setCandidate(user(30, Role.CANDIDATE));
        round1 = interview(101L, 1);
        round2 = interview(102L, 2);
        when(applicationRepository.findById(100L)).thenReturn(Optional.of(application));
        when(interviewRepository.findById(101L)).thenReturn(Optional.of(round1));
        when(interviewRepository.findById(102L)).thenReturn(Optional.of(round2));
        when(interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application)).thenReturn(List.of(round1, round2));
        when(repository.findByInterviewIdAndEvaluatorIdForUpdate(anyLong(), eq(20L))).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(CandidateEvaluation.class))).thenAnswer(inv -> {
            CandidateEvaluation saved = inv.getArgument(0);
            saved.setId(8L);
            return saved;
        });
        when(repository.findByInterviewIdOrderByUpdatedAtDesc(101L)).thenReturn(List.of());
        when(repository.findByApplicationIdOrderByUpdatedAtDesc(100L)).thenReturn(List.of());
        when(repository.findByInterviewIdAndEvaluatorIdOrderByUpdatedAtDesc(anyLong(), anyLong())).thenReturn(List.of());
        when(repository.findByApplicationIdAndEvaluatorIdOrderByUpdatedAtDesc(anyLong(), anyLong())).thenReturn(List.of());
        when(repository.findForApplicationsByEvaluator(any(), anyLong())).thenReturn(List.of());
        doNothing().when(userService).assertCanEvaluateCandidates(employer);
    }

    private Interview interview(long id, int round) {
        Interview i = new Interview();
        i.setId(id);
        i.setApplication(application);
        i.setRoundNumber(round);
        i.setScheduledAt(LocalDateTime.now().plusDays(round));
        i.setDurationMinutes(60);
        i.setStatus(InterviewStatus.COMPLETED);
        return i;
    }

    @Test
    void savesFiveScoresForSelectedInterviewRound() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setSkillScore(BigDecimal.valueOf(9));
        request.setExperienceScore(BigDecimal.valueOf(8));
        request.setTechnicalScore(BigDecimal.valueOf(10));
        request.setInterviewScore(BigDecimal.valueOf(8));
        request.setCultureFitScore(BigDecimal.valueOf(9));
        request.setRecommendation(EvaluationRecommendation.HIRE);
        request.setComments("Đạt");

        CandidateEvaluation saved = service.save(100L, employer, request);

        assertEquals(101L, saved.getInterview().getId());
        assertEquals(0, saved.getSkillScore().compareTo(BigDecimal.valueOf(9)));
        assertEquals(8.8, saved.getOverallScore(), 0.0001);
        verify(repository).findByInterviewIdAndEvaluatorIdForUpdate(101L, 20L);
        verify(repository).saveAndFlush(any(CandidateEvaluation.class));
        verify(auditLogService).record(eq(employer), eq("SAVE_CANDIDATE_SCORECARD"), eq("INTERVIEW"), eq(101L), any(), any(), contains("Overall"));
    }

    @Test
    void sameEvaluatorCanScoreDifferentInterviewRounds() {
        CandidateEvaluation existing = new CandidateEvaluation();
        existing.setInterview(round1);
        existing.setEvaluator(employer);
        when(repository.findByInterviewIdAndEvaluatorIdForUpdate(102L, 20L)).thenReturn(Optional.empty());

        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(102L);
        request.setSkillScore(BigDecimal.valueOf(8));
        request.setExperienceScore(BigDecimal.valueOf(8));
        request.setTechnicalScore(BigDecimal.valueOf(8));
        request.setInterviewScore(BigDecimal.valueOf(8));
        request.setCultureFitScore(BigDecimal.valueOf(8));
        request.setRecommendation(EvaluationRecommendation.NO_HIRE);

        CandidateEvaluation saved = service.save(100L, employer, request);

        assertEquals(round2, saved.getInterview());
    }

    @Test
    void cannotScoreRoundFromAnotherApplication() {
        Application anotherApp = new Application();
        anotherApp.setId(999L);
        round2.setApplication(anotherApp);
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(102L);

        assertThrows(BadRequestException.class, () -> service.save(100L, employer, request));
    }

    @Test
    void interviewerCanOnlySeeOwnScorecardsForAssignedRound() {
        User interviewer = employer(21, company, UserStatus.ACTIVE);
        interviewer.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        round1.setInterviewerUser(interviewer);
        CandidateEvaluation mine = evaluation(round1, 8);
        mine.setEvaluator(interviewer);
        CandidateEvaluation other = evaluation(round1, 9);
        other.setEvaluator(employer);
        when(interviewRepository.findById(101L)).thenReturn(Optional.of(round1));
        when(repository.findByInterviewIdAndEvaluatorIdOrderByUpdatedAtDesc(101L, interviewer.getId())).thenReturn(List.of(mine));
        doNothing().when(userService).assertCanEvaluateCandidates(interviewer);

        List<CandidateEvaluation> visible = service.listByRound(100L, 101L, interviewer);

        assertEquals(1, visible.size());
        assertSame(interviewer, visible.get(0).getEvaluator());
        verify(repository).findByInterviewIdAndEvaluatorIdOrderByUpdatedAtDesc(101L, interviewer.getId());
        verify(repository, never()).findByInterviewIdOrderByUpdatedAtDesc(101L);
    }

    @Test
    void ownerCanSeeAllScorecardsForRound() {
        CandidateEvaluation one = evaluation(round1, 8);
        one.setEvaluator(employer);
        CandidateEvaluation two = evaluation(round1, 9);
        User otherRecruiter = employer(22, company, UserStatus.ACTIVE);
        two.setEvaluator(otherRecruiter);
        when(repository.findByInterviewIdOrderByUpdatedAtDesc(101L)).thenReturn(List.of(one, two));

        List<CandidateEvaluation> visible = service.listByRound(100L, 101L, employer);

        assertEquals(2, visible.size());
        verify(repository).findByInterviewIdOrderByUpdatedAtDesc(101L);
    }

    @Test
    void averageUsesEvaluatorsAcrossAllRoundsForCandidateSummary() {
        CandidateEvaluation one = evaluation(round1, 10);
        CandidateEvaluation two = evaluation(round2, 6);
        when(repository.findByApplicationIdOrderByUpdatedAtDesc(100L)).thenReturn(List.of(one, two));

        assertEquals(8.0, service.averageOverall(100L, employer));
    }

    @Test
    void scorecardRequiresCompletedInterviewAndRecommendation() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setSkillScore(BigDecimal.valueOf(8));
        request.setExperienceScore(BigDecimal.valueOf(8));
        request.setTechnicalScore(BigDecimal.valueOf(8));
        request.setInterviewScore(BigDecimal.valueOf(8));
        request.setCultureFitScore(BigDecimal.valueOf(8));

        round1.setStatus(InterviewStatus.SCHEDULED);
        assertThrows(BadRequestException.class, () -> service.save(100L, employer, request));

        round1.setStatus(InterviewStatus.COMPLETED);
        assertThrows(BadRequestException.class, () -> service.save(100L, employer, request));
    }

    @Test
    void acceptsDecimalScoresUpToTwoFractionDigitsAndCalculatesExactOverall() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setSkillScore(new BigDecimal("9.25"));
        request.setExperienceScore(new BigDecimal("8.60"));
        request.setTechnicalScore(new BigDecimal("9.80"));
        request.setInterviewScore(new BigDecimal("8.55"));
        request.setCultureFitScore(new BigDecimal("9.10"));
        request.setRecommendation(EvaluationRecommendation.HIRE);

        CandidateEvaluation saved = service.save(100L, employer, request);

        assertEquals(new BigDecimal("9.25"), saved.getSkillScore());
        assertEquals(new BigDecimal("9.06"), saved.getOverallScoreDecimal());
        assertEquals(9.06, saved.getOverallScore(), 0.0001);
    }

    @Test
    void rejectsScoreWithMoreThanTwoDecimalPlaces() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setSkillScore(new BigDecimal("9.256"));
        request.setExperienceScore(new BigDecimal("8.60"));
        request.setTechnicalScore(new BigDecimal("9.80"));
        request.setInterviewScore(new BigDecimal("8.55"));
        request.setCultureFitScore(new BigDecimal("9.10"));
        request.setRecommendation(EvaluationRecommendation.HIRE);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.save(100L, employer, request));
        assertTrue(ex.getMessage().contains("2 chữ số thập phân"));
    }

    @Test
    void staleScorecardVersionIsRejected() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setRecommendation(EvaluationRecommendation.HIRE);
        request.setSkillScore(BigDecimal.valueOf(8));
        request.setExperienceScore(BigDecimal.valueOf(8));
        request.setTechnicalScore(BigDecimal.valueOf(8));
        request.setInterviewScore(BigDecimal.valueOf(8));
        request.setCultureFitScore(BigDecimal.valueOf(8));
        request.setVersion(3L);

        round1.setStatus(InterviewStatus.COMPLETED);
        CandidateEvaluation existing = evaluation(round1, 8);
        existing.setId(900L);
        existing.setVersion(4L);
        when(repository.findByInterviewIdAndEvaluatorIdForUpdate(101L, employer.getId())).thenReturn(java.util.Optional.of(existing));

        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.save(100L, employer, request));
    }

    @Test
    void existingScorecardRequiresVersionButNewScorecardDoesNot() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setRecommendation(EvaluationRecommendation.HIRE);
        request.setSkillScore(BigDecimal.valueOf(8));
        request.setExperienceScore(BigDecimal.valueOf(8));
        request.setTechnicalScore(BigDecimal.valueOf(8));
        request.setInterviewScore(BigDecimal.valueOf(8));
        request.setCultureFitScore(BigDecimal.valueOf(8));
        assertDoesNotThrow(() -> service.save(100L, employer, request));

        CandidateEvaluation existing = evaluation(round1, 8);
        existing.setId(901L);
        existing.setVersion(2L);
        when(repository.findByInterviewIdAndEvaluatorIdForUpdate(101L, employer.getId()))
                .thenReturn(Optional.of(existing));
        assertThrows(vn.chuyennghe.common.exception.ConflictException.class,
                () -> service.save(100L, employer, request));
    }

    @Test
    void scorecardCannotBeSavedAfterTerminalApplication() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setRecommendation(EvaluationRecommendation.HIRE);
        application.setStatus(ApplicationStatus.REJECTED);
        assertThrows(BadRequestException.class, () -> service.save(100L, employer, request));
    }

    @Test
    void scorecardIsReadOnlyAfterInterviewPhase() {
        CandidateEvaluationRequest request = new CandidateEvaluationRequest();
        request.setInterviewId(101L);
        request.setRecommendation(EvaluationRecommendation.HIRE);
        for (ApplicationStatus status : List.of(ApplicationStatus.OFFER, ApplicationStatus.ACCEPTED,
                ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN)) {
            application.setStatus(status);
            assertThrows(BadRequestException.class, () -> service.save(100L, employer, request), status.name());
        }
    }

    private CandidateEvaluation evaluation(Interview interview, int score) {
        CandidateEvaluation e = new CandidateEvaluation();
        e.setApplication(application);
        e.setInterview(interview);
        e.setEvaluator(employer);
        BigDecimal value = BigDecimal.valueOf(score);
        e.setSkillScore(value); e.setExperienceScore(value); e.setTechnicalScore(value); e.setInterviewScore(value); e.setCultureFitScore(value);
        return e;
    }
}
