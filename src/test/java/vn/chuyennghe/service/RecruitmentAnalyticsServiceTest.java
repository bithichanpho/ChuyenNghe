package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import vn.chuyennghe.dto.RecruitmentAnalytics;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.repository.ApplicationStatusAnalyticsRow;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IRecruitmentAnalyticsRepository;
import vn.chuyennghe.repository.JobAnalyticsRow;

import java.util.List;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecruitmentAnalyticsServiceTest {

    @Mock IJobRepository jobRepository;
    @Mock IApplicationRepository applicationRepository;
    @Mock IRecruitmentAnalyticsRepository analyticsRepository;
    @Mock IApplicationStatusHistoryRepository statusHistoryRepository;
    @Mock ApplicationStatusAnalyticsRow submitted;
    @Mock ApplicationStatusAnalyticsRow screening;

    @Test
    void funnelUsesEverReachedTransitionsNotCurrentStatus() {
        when(jobRepository.countByCompanyId(1L)).thenReturn(5L);
        when(jobRepository.countByCompanyIdAndStatus(1L, JobStatus.ACTIVE)).thenReturn(3L);
        when(jobRepository.countByCompanyIdAndStatus(1L, JobStatus.PENDING_APPROVAL)).thenReturn(1L);
        when(jobRepository.countByCompanyIdAndStatus(1L, JobStatus.CLOSED)).thenReturn(1L);
        when(jobRepository.countByCompanyIdAndStatus(1L, JobStatus.EXPIRED)).thenReturn(0L);
        when(applicationRepository.countByJobCompanyId(1L)).thenReturn(20L);
        when(analyticsRepository.sumViews(1L)).thenReturn(200L);
        when(analyticsRepository.countOfferDeclinedApplications(1L)).thenReturn(3L);
        when(analyticsRepository.countWithdrawnApplicationsExcludingOfferDeclined(1L)).thenReturn(2L);
        when(submitted.getStatus()).thenReturn(ApplicationStatus.SUBMITTED);
        when(submitted.getTotal()).thenReturn(5L);
        when(screening.getStatus()).thenReturn(ApplicationStatus.SCREENING);
        when(screening.getTotal()).thenReturn(5L);
        when(analyticsRepository.countApplicationsByStatus(1L)).thenReturn(List.of(submitted, screening));
        when(statusHistoryRepository.countApplicationsReached(1L, ApplicationStatus.INTERVIEW)).thenReturn(8L);
        when(statusHistoryRepository.countApplicationsReached(1L, ApplicationStatus.OFFER)).thenReturn(4L);
        when(statusHistoryRepository.countApplicationsReached(1L, ApplicationStatus.ACCEPTED)).thenReturn(2L);
        when(analyticsRepository.jobMetrics(eq(1L), any())).thenReturn(List.<JobAnalyticsRow>of());
        when(analyticsRepository.countApplicationsBetween(eq(1L), any(), any())).thenReturn(4L);
        when(statusHistoryRepository.countApplicationsReachedBetween(eq(1L), eq(ApplicationStatus.INTERVIEW), any(), any())).thenReturn(2L);
        when(statusHistoryRepository.countApplicationsReachedBetween(eq(1L), eq(ApplicationStatus.ACCEPTED), any(), any())).thenReturn(1L);
        when(analyticsRepository.countOfferDeclinedBetween(eq(1L), any(), any())).thenReturn(1L);

        var result = service(Clock.systemDefaultZone()).build(1L);

        assertEquals(20L, result.getTotalApplications());
        assertEquals(8L, result.getInterviewApplications());
        assertEquals(4L, result.getOfferApplications());
        assertEquals(2L, result.getAcceptedApplications());
        assertEquals(3L, result.getOfferDeclinedApplications());
        assertEquals(2L, result.getWithdrawnApplications());
        assertEquals(75.0, result.getOfferDeclinedRate());
        assertEquals(40.0, result.getApplyToInterviewRate());
        assertEquals(50.0, result.getInterviewToOfferRate());
        assertEquals(50.0, result.getOfferToAcceptedRate());
        assertEquals(10.0, result.getApplicationToAcceptedRate());
        assertEquals(6, result.getMonthly().size());
        assertEquals(4L, result.getMonthly().get(5).getApplications());
        assertEquals(2L, result.getMonthly().get(5).getInterviews());
        assertEquals(1L, result.getMonthly().get(5).getAccepted());
        assertEquals(1L, result.getMonthly().get(5).getOfferDeclined());
    }
    @Test
    void separatesWithdrawnBeforeOfferFromOfferDeclined() {
        when(jobRepository.countByCompanyId(2L)).thenReturn(1L);
        when(jobRepository.countByCompanyIdAndStatus(2L, JobStatus.ACTIVE)).thenReturn(1L);
        when(jobRepository.countByCompanyIdAndStatus(2L, JobStatus.PENDING_APPROVAL)).thenReturn(0L);
        when(jobRepository.countByCompanyIdAndStatus(2L, JobStatus.CLOSED)).thenReturn(0L);
        when(jobRepository.countByCompanyIdAndStatus(2L, JobStatus.EXPIRED)).thenReturn(0L);
        when(applicationRepository.countByJobCompanyId(2L)).thenReturn(10L);
        when(analyticsRepository.sumViews(2L)).thenReturn(100L);
        when(analyticsRepository.countOfferDeclinedApplications(2L)).thenReturn(2L);
        when(analyticsRepository.countWithdrawnApplicationsExcludingOfferDeclined(2L)).thenReturn(3L);
        when(analyticsRepository.countApplicationsByStatus(2L)).thenReturn(List.of());
        when(statusHistoryRepository.countApplicationsReached(2L, ApplicationStatus.INTERVIEW)).thenReturn(5L);
        when(statusHistoryRepository.countApplicationsReached(2L, ApplicationStatus.OFFER)).thenReturn(4L);
        when(statusHistoryRepository.countApplicationsReached(2L, ApplicationStatus.ACCEPTED)).thenReturn(1L);
        when(analyticsRepository.jobMetrics(eq(2L), any())).thenReturn(List.of());
        when(analyticsRepository.countApplicationsBetween(eq(2L), any(), any())).thenReturn(0L);
        when(statusHistoryRepository.countApplicationsReachedBetween(eq(2L), eq(ApplicationStatus.INTERVIEW), any(), any())).thenReturn(0L);
        when(statusHistoryRepository.countApplicationsReachedBetween(eq(2L), eq(ApplicationStatus.ACCEPTED), any(), any())).thenReturn(0L);
        when(analyticsRepository.countOfferDeclinedBetween(eq(2L), any(), any())).thenReturn(0L);

        RecruitmentAnalytics result = service(Clock.systemDefaultZone()).build(2L);

        assertEquals(3L, result.getWithdrawnApplications());
        assertEquals(2L, result.getOfferDeclinedApplications());
        assertEquals(50.0, result.getOfferDeclinedRate());
    }

    @Test
    void monthlyAnalyticsUsesBusinessClockAtTimezoneBoundary() {
        Clock businessClock = Clock.fixed(Instant.parse("2026-09-30T17:30:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

        service(businessClock).build(3L);

        verify(analyticsRepository).countApplicationsBetween(3L,
                LocalDateTime.of(2026, 10, 1, 0, 0), LocalDateTime.of(2026, 11, 1, 0, 0));
    }

    private RecruitmentAnalyticsService service(Clock clock) {
        return new RecruitmentAnalyticsService(jobRepository, applicationRepository, analyticsRepository,
                statusHistoryRepository, clock);
    }

}
