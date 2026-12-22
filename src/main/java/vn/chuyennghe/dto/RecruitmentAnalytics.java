package vn.chuyennghe.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.chuyennghe.model.entity.ApplicationStatus;

import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class RecruitmentAnalytics {
    private long totalJobs;
    private long activeJobs;
    private long pendingJobs;
    private long closedJobs;
    private long expiredJobs;
    private long totalViews;
    private long totalApplications;
    private long acceptedApplications;
    private long submittedApplications;
    private long screeningApplications;
    private long interviewApplications;
    private long offerApplications;
    private long rejectedApplications;
    private long withdrawnApplications;
    private long offerDeclinedApplications;
    private double offerDeclinedRate;
    private double applyToInterviewRate;
    private double interviewToOfferRate;
    private double offerToAcceptedRate;
    private double applicationToAcceptedRate;
    private List<MonthlyMetric> monthly = new ArrayList<>();
    private List<JobMetric> jobs = new ArrayList<>();

    public long count(ApplicationStatus status) {
        if (status == null) return 0;
        return switch (status) {
            case SUBMITTED -> submittedApplications;
            case SCREENING -> screeningApplications;
            case INTERVIEW -> interviewApplications;
            case OFFER -> offerApplications;
            case ACCEPTED -> acceptedApplications;
            case REJECTED -> rejectedApplications;
            case WITHDRAWN -> withdrawnApplications;
        };
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class MonthlyMetric {
        private String label;
        private long applications;
        private long interviews;
        private long accepted;
        private long offerDeclined;
        private int maxBarPercent;
        private int interviewBarPercent;
        private int acceptedBarPercent;

        public MonthlyMetric(String label, long applications, long interviews, long accepted) {
            this(label, applications, interviews, accepted, 0L);
        }

        public MonthlyMetric(String label, long applications, long interviews, long accepted, long offerDeclined) {
            this.label = label;
            this.applications = applications;
            this.interviews = interviews;
            this.accepted = accepted;
            this.offerDeclined = offerDeclined;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static class JobMetric {
        private Long jobId;
        private String title;
        private long views;
        private long applications;
        private long accepted;
        private int quantity;
        private double applicationRate;
        private double hireRate;

        public JobMetric(Long jobId, String title, long views, long applications, long accepted, int quantity) {
            this.jobId = jobId;
            this.title = title;
            this.views = views;
            this.applications = applications;
            this.accepted = accepted;
            this.quantity = quantity;
        }
    }
}
