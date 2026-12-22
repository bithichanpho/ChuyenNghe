package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.dto.RecruitmentAnalytics;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.repository.ApplicationStatusAnalyticsRow;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IRecruitmentAnalyticsRepository;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecruitmentAnalyticsService {
    private final IJobRepository jobRepository;
    private final IApplicationRepository applicationRepository;
    private final IRecruitmentAnalyticsRepository analyticsRepository;
    private final IApplicationStatusHistoryRepository statusHistoryRepository;
    private final Clock clock;

    public RecruitmentAnalytics build(Long companyId) {
        RecruitmentAnalytics dto = new RecruitmentAnalytics();
        dto.setTotalJobs(jobRepository.countByCompanyId(companyId));
        dto.setActiveJobs(jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.ACTIVE));
        dto.setPendingJobs(jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.PENDING_APPROVAL));
        dto.setClosedJobs(jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.CLOSED));
        dto.setExpiredJobs(jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.EXPIRED));
        dto.setTotalViews(analyticsRepository.sumViews(companyId));
        dto.setTotalApplications(applicationRepository.countByJobCompanyId(companyId));

        Map<ApplicationStatus, Long> current = new EnumMap<>(ApplicationStatus.class);
        for (ApplicationStatusAnalyticsRow row : analyticsRepository.countApplicationsByStatus(companyId)) {
            current.put(row.getStatus(), row.getTotal());
        }
        dto.setSubmittedApplications(current.getOrDefault(ApplicationStatus.SUBMITTED, 0L));
        dto.setScreeningApplications(current.getOrDefault(ApplicationStatus.SCREENING, 0L));
        dto.setRejectedApplications(current.getOrDefault(ApplicationStatus.REJECTED, 0L));
        long offerDeclined = analyticsRepository.countOfferDeclinedApplications(companyId);
        long withdrawnBeforeOffer = analyticsRepository.countWithdrawnApplicationsExcludingOfferDeclined(companyId);
        dto.setOfferDeclinedApplications(offerDeclined);
        dto.setWithdrawnApplications(withdrawnBeforeOffer);

        long reachedInterview = statusHistoryRepository.countApplicationsReached(companyId, ApplicationStatus.INTERVIEW);
        long reachedOffer = statusHistoryRepository.countApplicationsReached(companyId, ApplicationStatus.OFFER);
        long reachedAccepted = statusHistoryRepository.countApplicationsReached(companyId, ApplicationStatus.ACCEPTED);
        dto.setInterviewApplications(reachedInterview);
        dto.setOfferApplications(reachedOffer);
        dto.setAcceptedApplications(reachedAccepted);
        dto.setApplyToInterviewRate(percent(reachedInterview, dto.getTotalApplications()));
        dto.setInterviewToOfferRate(percent(reachedOffer, reachedInterview));
        dto.setOfferToAcceptedRate(percent(reachedAccepted, reachedOffer));
        dto.setApplicationToAcceptedRate(percent(reachedAccepted, dto.getTotalApplications()));
        dto.setOfferDeclinedRate(percent(offerDeclined, reachedOffer));

        List<RecruitmentAnalytics.JobMetric> jobs = analyticsRepository.jobMetrics(companyId, PageRequest.of(0, 10))
                .stream().map(row -> {
                    RecruitmentAnalytics.JobMetric item = new RecruitmentAnalytics.JobMetric(
                            row.getJobId(), row.getTitle(), row.getViews(), row.getApplications(), row.getAccepted(), row.getQuantity());
                    item.setApplicationRate(percent(row.getApplications(), row.getViews()));
                    item.setHireRate(percent(row.getAccepted(), row.getApplications()));
                    return item;
                }).toList();
        dto.setJobs(jobs);

        buildMonthly(dto, companyId);
        return dto;
    }

    private void buildMonthly(RecruitmentAnalytics dto, Long companyId) {
        YearMonth current = YearMonth.now(clock);
        List<RecruitmentAnalytics.MonthlyMetric> values = new ArrayList<>();
        long max = 0;
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            LocalDateTime from = ym.atDay(1).atStartOfDay();
            LocalDateTime to = ym.plusMonths(1).atDay(1).atStartOfDay();
            long apps = analyticsRepository.countApplicationsBetween(companyId, from, to);
            long interviews = statusHistoryRepository.countApplicationsReachedBetween(companyId, ApplicationStatus.INTERVIEW, from, to);
            long accepted = statusHistoryRepository.countApplicationsReachedBetween(companyId, ApplicationStatus.ACCEPTED, from, to);
            long offerDeclined = analyticsRepository.countOfferDeclinedBetween(companyId, from, to);
            values.add(new RecruitmentAnalytics.MonthlyMetric(ym.format(DateTimeFormatter.ofPattern("MM/yyyy")), apps, interviews, accepted, offerDeclined));
            max = Math.max(max, apps);
        }
        final long chartMax = Math.max(max, 1);
        values.forEach(m -> {
            m.setMaxBarPercent((int) Math.round(m.getApplications() * 100.0 / chartMax));
            long apps = Math.max(m.getApplications(), 1);
            m.setInterviewBarPercent((int) Math.min(100, Math.round(m.getInterviews() * 100.0 / apps)));
            m.setAcceptedBarPercent((int) Math.min(100, Math.round(m.getAccepted() * 100.0 / apps)));
        });
        dto.setMonthly(values);
    }

    private double percent(long numerator, long denominator) {
        if (denominator <= 0) return 0d;
        return Math.round((numerator * 100.0 / denominator) * 10.0) / 10.0;
    }
}
