package vn.chuyennghe.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;

import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Tạo một scenario độc lập để kiểm thử workflow Interview -> Scorecard -> Offer
 * trên database MSSQL/H2 đã có sẵn dữ liệu nền.
 *
 * Seed sẵn scorecard HIRE cho vòng kỹ thuật (round 2) để có thể kiểm thử
 * trực tiếp workflow Recruiter -> Offer. Nếu scorecard round 2 đã tồn tại thì
 * giữ nguyên dữ liệu để không ghi đè kết quả test của người dùng.
 */
@Configuration
@Order(110)
@ConditionalOnProperty(name = "chuyennghe.seed.recruitment-test", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
@Slf4j
public class RecruitmentTestScenarioSeeder implements CommandLineRunner {

    private static final String DEMO_CANDIDATE_EMAIL = "minhanh@example.com";
    private static final String DEMO_CANDIDATE_NAME = "Trần Minh Anh";
    private static final String DEMO_JOB_TITLE = "[DEMO] Front-end ReactJS – Minhanh Scorecard & Offer Test";

    private final IUserRepository userRepository;
    private final ICompanyRepository companyRepository;
    private final IJobRepository jobRepository;
    private final IApplicationRepository applicationRepository;
    private final ICandidateProfileRepository profileRepository;
    private final IInterviewRepository interviewRepository;
    private final IApplicationStatusHistoryRepository statusHistoryRepository;
    private final ICandidateEvaluationRepository evaluationRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    @Override
    @Transactional
    public void run(String... args) {
        Company company = companyRepository.findFirstByNameIgnoreCase("Sông Cái Digital").orElse(null);
        User owner = userRepository.findByEmail("hr@songcai.example.com").orElse(null);
        User interviewer = userRepository.findByEmail("interviewer@songcai.example.com").orElse(null);

        if (company == null || owner == null || interviewer == null) {
            log.warn("Không thể tạo scenario test Scorecard: cần có Sông Cái Digital + hr@songcai.example.com + interviewer@songcai.example.com.");
            return;
        }

        Job demoJob = findOrCreateDemoJob(company, owner);
        User candidate = findOrCreateCandidate();
        ensureCandidateProfile(candidate);
        Application application = findOrCreateApplication(candidate, demoJob, owner);
        ensureCompletedRounds(application, interviewer);
        ensureRound2HireScorecard(application, interviewer);

        log.info("Scenario test recruitment sẵn sàng: candidate={} ({}) / password=12345678 / job={} / application={}. "
                        + "Round 2 đã COMPLETED + HIRE scorecard; Interviewer login={} / Recruiter login={}.",
                DEMO_CANDIDATE_EMAIL, candidate.getFullName(), demoJob.getTitle(), application.getId(),
                interviewer.getEmail(), owner.getEmail());
    }

    private Job findOrCreateDemoJob(Company company, User owner) {
        return jobRepository.findAll().stream()
                .filter(j -> DEMO_JOB_TITLE.equals(j.getTitle()))
                .findFirst()
                .orElseGet(() -> {
                    Job job = new Job();
                    job.setCompany(company);
                    job.setCreatedBy(owner);
                    job.setTitle(DEMO_JOB_TITLE);
                    job.setIndustry("Công nghệ thông tin");
                    job.setLocation("TP. Hồ Chí Minh");
                    job.setEmploymentType(EmploymentType.FULL_TIME);
                    job.setLevel(JobLevel.STAFF);
                    job.setSalaryMin(18);
                    job.setSalaryMax(30);
                    job.setNegotiable(false);
                    job.setFeatured(false);
                    job.setTags("ReactJS, TypeScript, Scorecard, Offer Test");
                    job.setDescription(String.join("\n",
                            "- Tin demo dành riêng cho kiểm thử workflow Interview → Scorecard → Offer.",
                            "- Có 2 vòng phỏng vấn đã hoàn thành để kiểm tra scorecard theo từng round."));
                    job.setRequirements(String.join("\n",
                            "- Có kinh nghiệm ReactJS/TypeScript.",
                            "- Dùng dữ liệu demo để kiểm thử chức năng tuyển dụng."));
                    job.setBenefits(String.join("\n",
                            "- Đây là tin nội bộ phục vụ kiểm thử.",
                            "- Có thể dùng để kiểm tra capacity/offer sau khi đánh giá."));
                    job.setDeadline(LocalDate.now(clock).plusDays(30));
                    job.setStatus(JobStatus.ACTIVE);
                    job.setQuantity(1);
                    job.setPostedAt(LocalDateTime.now(clock).minusDays(1));
                    return jobRepository.save(job);
                });
    }

    private User findOrCreateCandidate() {
        return userRepository.findByEmail(DEMO_CANDIDATE_EMAIL)
                .orElseGet(() -> {
                    User candidate = new User(
                            DEMO_CANDIDATE_EMAIL,
                            passwordEncoder.encode("12345678"),
                            DEMO_CANDIDATE_NAME,
                            Role.CANDIDATE);
                    candidate.setStatus(UserStatus.ACTIVE);
                    candidate.setEmailVerified(true);
                    candidate.setEmailVerifiedAt(LocalDateTime.now(clock));
                    candidate.setCompany(null);
                    candidate.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
                    candidate.setCompanyMemberRole(null);
                    return userRepository.save(candidate);
                });
    }

    private void ensureCandidateProfile(User candidate) {
        if (profileRepository.findByUser(candidate).isPresent()) {
            return;
        }
        CandidateProfile profile = new CandidateProfile(candidate);
        profile.setTitle("Lập trình viên Front-end (ReactJS)");
        profile.setPhone("0908 888 888");
        profile.setSummary("Trần Minh Anh — ứng viên demo dùng để kiểm thử workflow Interview → Scorecard → Offer.");
        profile.setExperience(String.join("\n",
                "2022 – nay · Front-end Developer",
                "- ReactJS, TypeScript, REST API",
                "- Làm việc với design system và code review"));
        profile.setExperienceYears(4);
        profile.setEducation("2018 – 2022 · Đại học Công nghệ Thông tin\nKỹ thuật phần mềm");
        profile.setSkills("ReactJS, TypeScript, JavaScript, Git, REST API");
        profile.setOnboardingCompleted(true);
        profileRepository.save(profile);
    }

    private Application findOrCreateApplication(User candidate, Job job, User actor) {
        return applicationRepository.findByJobIdAndCandidateIdOrderByAppliedAtDesc(job.getId(), candidate.getId())
                .stream()
                .findFirst()
                .orElseGet(() -> {
                    LocalDateTime appliedAt = LocalDateTime.now(clock).minusDays(5);
                    Application app = new Application();
                    app.setJob(job);
                    app.setCandidate(candidate);
                    app.setStatus(ApplicationStatus.INTERVIEW);
                    app.setSubmissionType(ApplicationSubmissionType.WEB_PROFILE);
                    app.setCoverNote("Ứng viên demo để kiểm thử Scorecard và Offer.");
                    app.setSnapshotName(candidate.getFullName());
                    app.setSnapshotEmail(candidate.getEmail());
                    profileRepository.findByUser(candidate).ifPresent(p -> {
                        app.setSnapshotTitle(p.getTitle());
                        app.setSnapshotPhone(p.getPhone());
                        app.setSnapshotSkills(p.getSkills());
                        app.setSnapshotExperience(p.getExperience());
                        app.setSnapshotExperienceYears(p.getExperienceYears());
                        app.setSnapshotSummary(p.getSummary());
                        app.setSnapshotEducation(p.getEducation());
                        app.setSnapshotJobTitle(job.getTitle());
                        app.setSnapshotCompanyName(job.getCompany().getName());
                        app.setSnapshotJobLocation(job.getLocation());
                        app.setSnapshotEmploymentType(job.getEmploymentType().name());
                        app.setSnapshotSalaryText(job.getSalaryText());
                    });
                    app.setAppliedAt(appliedAt);
                    app.setUpdatedAt(appliedAt.plusDays(3));

                    ApplicationEvent submitted = new ApplicationEvent(
                            ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn ứng tuyển",
                            ApplicationEvent.EventState.DONE, appliedAt);
                    ApplicationEvent screening = new ApplicationEvent(
                            ApplicationEvent.CODE_SCREENING, "Nhà tuyển dụng xem hồ sơ",
                            ApplicationEvent.EventState.DONE, appliedAt.plusDays(1));
                    ApplicationEvent interview = new ApplicationEvent(
                            ApplicationEvent.CODE_INTERVIEW, "Phỏng vấn",
                            ApplicationEvent.EventState.CURRENT, appliedAt.plusDays(3));
                    ApplicationEvent result = new ApplicationEvent(
                            ApplicationEvent.CODE_RESULT, "Kết quả cuối cùng",
                            ApplicationEvent.EventState.NONE, null);
                    app.addEvent(submitted);
                    app.addEvent(screening);
                    app.addEvent(interview);
                    app.addEvent(result);

                    Application saved = applicationRepository.save(app);
                    statusHistoryRepository.save(new ApplicationStatusHistory(
                            saved, null, ApplicationStatus.SUBMITTED, candidate,
                            appliedAt, "Demo application submitted"));
                    statusHistoryRepository.save(new ApplicationStatusHistory(
                            saved, ApplicationStatus.SUBMITTED, ApplicationStatus.SCREENING, actor,
                            appliedAt.plusDays(1), "Demo screening completed"));
                    statusHistoryRepository.save(new ApplicationStatusHistory(
                            saved, ApplicationStatus.SCREENING, ApplicationStatus.INTERVIEW, actor,
                            appliedAt.plusDays(3), "Demo interview rounds completed"));
                    return saved;
                });
    }

    private void ensureCompletedRounds(Application application, User interviewer) {
        var rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application);
        LocalDateTime base = LocalDateTime.now(clock).minusDays(2);

        Interview round1 = rounds.stream()
                .filter(i -> i.getRoundNumber() == 1)
                .findFirst()
                .orElseGet(() -> completedInterview(application, interviewer, 1,
                        "Vòng HR / Screening", base.withHour(9).withMinute(30),
                        "Đánh giá tổng quan kinh nghiệm và cách giao tiếp.",
                        "Đạt vòng HR."));
        normalizeDemoCompletedRound(round1, application, interviewer, 1,
                "Vòng HR / Screening", base.withHour(9).withMinute(30),
                "Đánh giá tổng quan kinh nghiệm và cách giao tiếp.",
                "Đạt vòng HR.");
        interviewRepository.save(round1);

        Interview round2 = rounds.stream()
                .filter(i -> i.getRoundNumber() == 2)
                .findFirst()
                .orElseGet(() -> completedInterview(application, interviewer, 2,
                        "Vòng kỹ thuật ReactJS", base.plusDays(1).withHour(14).withMinute(0),
                        "Đánh giá ReactJS, TypeScript, kiến trúc component và tư duy giải quyết vấn đề.",
                        "Đã hoàn thành; chờ scorecard interviewer."));
        normalizeDemoCompletedRound(round2, application, interviewer, 2,
                "Vòng kỹ thuật ReactJS", base.plusDays(1).withHour(14).withMinute(0),
                "Đánh giá ReactJS, TypeScript, kiến trúc component và tư duy giải quyết vấn đề.",
                "Đã hoàn thành; chờ scorecard interviewer.");
        interviewRepository.save(round2);

        if (application.getStatus() != ApplicationStatus.INTERVIEW) {
            application.setStatus(ApplicationStatus.INTERVIEW);
            application.setUpdatedAt(LocalDateTime.now(clock));
            applicationRepository.save(application);
        }

        log.info("Demo application #{} có round 1 và round 2 ở trạng thái COMPLETED.", application.getId());
    }

    private void normalizeDemoCompletedRound(Interview interview, Application application, User interviewer,
                                             int roundNumber, String title, LocalDateTime scheduledAt,
                                             String note, String result) {
        interview.setApplication(application);
        interview.setRoundNumber(roundNumber);
        interview.setRoundTitle(title);
        if (interview.getStatus() != InterviewStatus.COMPLETED) {
            interview.setScheduledAt(scheduledAt);
            interview.setStatus(InterviewStatus.COMPLETED);
            interview.setResult(result);
            interview.setCandidateRespondedAt(scheduledAt.minusDays(1));
            interview.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        } else if (interview.getScheduledAt() == null) {
            interview.setScheduledAt(scheduledAt);
            interview.setCandidateRespondedAt(scheduledAt.minusDays(1));
            interview.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        }
        interview.setDurationMinutes(60);
        interview.setLocation("Văn phòng Sông Cái Digital — TP. Hồ Chí Minh");
        interview.setInterviewerUser(interviewer);
        interview.setInterviewer(interviewer.getFullName());
        interview.setNote(note);
        interview.setUpdatedAt(LocalDateTime.now(clock));
    }


    /**
     * Đánh dấu ứng viên đã vượt qua vòng kỹ thuật để có thể đi thẳng vào bước
     * Recruiter -> Tạo Offer. Không seed Offer sẵn, vì mục tiêu là để người dùng
     * tự kiểm thử toàn bộ form và các rule capacity/expiry của Offer.
     *
     * Idempotent: nếu interviewer đã có scorecard cho round 2 thì giữ nguyên dữ liệu
     * người dùng đã nhập, không ghi đè.
     */
    private void ensureRound2HireScorecard(Application application, User interviewer) {
        var rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(application);
        Interview round2 = rounds.stream()
                .filter(i -> i.getRoundNumber() == 2)
                .findFirst()
                .orElse(null);
        if (round2 == null || round2.getStatus() != InterviewStatus.COMPLETED) {
            log.warn("Không thể seed scorecard HIRE: application #{} chưa có round 2 COMPLETED.", application.getId());
            return;
        }

        if (evaluationRepository.findByInterviewIdAndEvaluatorId(round2.getId(), interviewer.getId()).isPresent()) {
            log.info("Giữ nguyên scorecard hiện có của round 2 / application #{}; không ghi đè dữ liệu test.",
                    application.getId());
            return;
        }

        CandidateEvaluation evaluation = new CandidateEvaluation();
        evaluation.setApplication(application);
        evaluation.setInterview(round2);
        evaluation.setEvaluator(interviewer);
        evaluation.setSkillScore(new BigDecimal("9.25"));
        evaluation.setExperienceScore(new BigDecimal("8.75"));
        evaluation.setTechnicalScore(new BigDecimal("9.50"));
        evaluation.setInterviewScore(new BigDecimal("8.80"));
        evaluation.setCultureFitScore(new BigDecimal("9.10"));
        evaluation.setRecommendation(EvaluationRecommendation.HIRE);
        evaluation.setComments("Ứng viên đã vượt qua vòng kỹ thuật ReactJS. Đạt yêu cầu về kỹ năng, kinh nghiệm và tư duy giải quyết vấn đề; có thể chuyển sang bước Offer.");
        LocalDateTime now = LocalDateTime.now(clock);
        evaluation.setCreatedAt(now);
        evaluation.setUpdatedAt(now);
        evaluationRepository.save(evaluation);

        log.info("Đã seed scorecard HIRE cho round 2 / application #{}: overall={}/10. Recruiter có thể tiếp tục tạo Offer.",
                application.getId(), evaluation.getOverallScoreDecimal());
    }

    private Interview completedInterview(Application application, User interviewer, int roundNumber,
                                         String title, LocalDateTime scheduledAt, String note, String result) {
        Interview interview = new Interview();
        interview.setApplication(application);
        interview.setRoundNumber(roundNumber);
        interview.setRoundTitle(title);
        interview.setScheduledAt(scheduledAt);
        interview.setDurationMinutes(60);
        interview.setLocation("Văn phòng Sông Cái Digital — TP. Hồ Chí Minh");
        interview.setInterviewerUser(interviewer);
        interview.setInterviewer(interviewer.getFullName());
        interview.setNote(note);
        interview.setStatus(InterviewStatus.COMPLETED);
        interview.setResult(result);
        interview.setCandidateRespondedAt(scheduledAt.minusDays(1));
        interview.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        interview.setUpdatedAt(scheduledAt.plusMinutes(65));
        return interview;
    }
}
