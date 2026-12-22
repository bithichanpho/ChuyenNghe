package vn.chuyennghe;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.Interview;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.common.legal.LegalConsentVersions;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IUserRepository;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static vn.chuyennghe.security.AuthSuccessHandler.SECURITY_VERSION_SESSION_KEY;

/**
 * Smoke test các route quan trọng bằng MVC + Thymeleaf thật. Các assertion này
 * phải thất bại nếu template hoặc fragment phát sinh TemplateInputException.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "chuyennghe.seed.enabled=true",
        "spring.datasource.url=jdbc:h2:mem:template-route-smoke;DB_CLOSE_DELAY=-1;MODE=MSSQLServer"
})
class TemplateRouteSmokeTest {

    private static final String CANDIDATE_EMAIL = "minhanh@example.com";
    private static final String EMPLOYER_EMAIL = "hr@songcai.example.com";
    private static final String INTERVIEWER_EMAIL = "interviewer@songcai.example.com";
    private static final String ADMIN_EMAIL = "admin@chuyennghe.vn";

    @Autowired MockMvc mockMvc;
    @Autowired IJobRepository jobRepository;
    @Autowired IApplicationRepository applicationRepository;
    @Autowired IInterviewRepository interviewRepository;
    @Autowired IUserRepository userRepository;

    @Test
    void jobDetailRendersThroughThymeleaf() throws Exception {
        Job job = jobRepository.findAll().stream()
                .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                .filter(j -> j.getCompany() != null && j.getCompany().isVerified())
                .filter(j -> j.getDeadline() == null || !j.getDeadline().isBefore(LocalDate.now()))
                .findFirst().orElseThrow();

        mockMvc.perform(get("/jobs/{id}", job.getId()).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(view().name("jobs/detail"))
                .andExpect(content().string(containsString(job.getTitle())))
                .andExpect(content().string(not(containsString("Internal Server Error"))));
    }

    @Test
    void publicJobPagesLinkCompanyNameToCompanyDetail() throws Exception {
        Job job = jobRepository.findAll().stream()
                .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                .filter(j -> j.getCompany() != null && j.getCompany().isVerified())
                .filter(j -> j.getDeadline() == null || !j.getDeadline().isBefore(LocalDate.now()))
                .max(java.util.Comparator.comparing(Job::getPostedAt).thenComparing(Job::getId))
                .orElseThrow();
        String companyLink = "<a href=\"/companies/" + job.getCompany().getId() + "\">"
                + job.getCompany().getName() + "</a>";

        mockMvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(companyLink)))
                .andExpect(content().string(not(containsString("Duyệt trong 24 giờ"))));
        mockMvc.perform(get("/jobs").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(companyLink)));
        mockMvc.perform(get("/jobs/{id}", job.getId()).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(companyLink)));
    }

    @Test
    void candidateDashboardAndApplicationsRenderThroughThymeleaf() throws Exception {
        mockMvc.perform(asCandidate("/candidate/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/dashboard"));

        mockMvc.perform(asCandidate("/candidate/applications"))
                .andExpect(status().isOk())
                .andExpect(view().name("candidate/applications"));
    }

    @Test
    void legalPagesArePublicAndRenderThroughThymeleaf() throws Exception {
        mockMvc.perform(get("/terms"))
                .andExpect(status().isOk())
                .andExpect(view().name("legal/terms"))
                .andExpect(content().string(containsString("Điều khoản dịch vụ")))
                .andExpect(content().string(containsString("Quyền và nghĩa vụ của ứng viên")))
                .andExpect(content().string(containsString("Khóa, hạn chế tài khoản và gỡ tin")))
                .andExpect(content().string(containsString(LegalConsentVersions.TERMS)))
                .andExpect(content().string(containsString("href=\"/terms\">Điều khoản dịch vụ</a>")))
                .andExpect(content().string(containsString("href=\"/privacy\">Chính sách quyền riêng tư</a>")));
        mockMvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andExpect(view().name("legal/privacy"))
                .andExpect(content().string(containsString("Chính sách quyền riêng tư")))
                .andExpect(content().string(containsString("CV và hồ sơ tại thời điểm ứng tuyển")))
                .andExpect(content().string(containsString("Interview, Scorecard và Offer")))
                .andExpect(content().string(containsString(LegalConsentVersions.PRIVACY)));

        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/register"))
                .andExpect(content().string(containsString("href=\"/terms\"")))
                .andExpect(content().string(containsString("href=\"/privacy\"")));
    }

    @Test
    void footerIsRoleAwareAndKeepsBrandAndLegalRow() throws Exception {
        mockMvc.perform(get("/").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<h4>Khám phá</h4>")))
                .andExpect(content().string(containsString("<h4>Ứng viên</h4>")))
                .andExpect(content().string(containsString("<h4>Nhà tuyển dụng</h4>")))
                .andExpect(content().string(not(containsString("Trang quản trị"))))
                .andExpect(content().string(not(containsString("href=\"#\""))));

        mockMvc.perform(asCandidate("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hồ sơ &amp; CV")))
                .andExpect(content().string(containsString("Đơn ứng tuyển")))
                .andExpect(content().string(not(containsString("Quản lý tin tuyển dụng"))))
                .andExpect(content().string(not(containsString("Trang quản trị"))));

        mockMvc.perform(asEmployer("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tổng quan")))
                .andExpect(content().string(containsString("Quản lý tin tuyển dụng")))
                .andExpect(content().string(containsString("Quản lý ứng viên")))
                .andExpect(content().string(not(containsString("Hồ sơ &amp; CV"))))
                .andExpect(content().string(not(containsString("Đơn ứng tuyển"))));

        mockMvc.perform(authenticatedGet("/", INTERVIEWER_EMAIL, "EMPLOYER"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Phỏng vấn của tôi")))
                .andExpect(content().string(containsString("Ứng viên được phân công")))
                .andExpect(content().string(not(containsString("Quản lý tin tuyển dụng"))));

        mockMvc.perform(authenticatedGet("/", ADMIN_EMAIL, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("<h4>Khám phá</h4>"))))
                .andExpect(content().string(not(containsString("Hồ sơ &amp; CV"))))
                .andExpect(content().string(not(containsString("Quản lý tin tuyển dụng"))))
                .andExpect(content().string(containsString("Tạp chí việc làm &amp; tuyển dụng — viết cho người đang tìm việc và người đang tuyển người.")))
                .andExpect(content().string(containsString("Nền tảng kết nối ứng viên và nhà tuyển dụng.")))
                .andExpect(content().string(containsString("© 2026 Chuyện Nghề · TP. Hồ Chí Minh")))
                .andExpect(content().string(containsString("href=\"/terms\"")))
                .andExpect(content().string(containsString("href=\"/privacy\"")))
                .andExpect(content().string(containsString("· Liên hệ")));
    }

    @Test
    void employerApplicationAndCompanyPagesRenderThroughThymeleaf() throws Exception {
        mockMvc.perform(asEmployer("/employer/candidates"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/candidates"));

        mockMvc.perform(asEmployer("/employer/company"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/company"));
    }

    @Test
    void employerCandidatesLinksEachCandidateToItsOwnCvAndJobToInternalManagement() throws Exception {
        User employer = userRepository.findByEmail(EMPLOYER_EMAIL).orElseThrow();
        Long companyId = employer.getCompany().getId();
        Application first = applicationRepository.findAll().stream()
                .filter(a -> belongsToCompany(a, companyId))
                .findFirst().orElseThrow();
        Application second = applicationRepository.findAll().stream()
                .filter(a -> belongsToCompany(a, companyId))
                .filter(a -> !a.getId().equals(first.getId()))
                .findFirst().orElseThrow();

        mockMvc.perform(asEmployer("/employer/candidates"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/candidates"))
                .andExpect(content().string(containsString("href=\"#cvModal-" + first.getId() + "\" data-cv-open data-cv-target=\"cvModal-" + first.getId() + "\"")))
                .andExpect(content().string(containsString("href=\"#cvModal-" + second.getId() + "\" data-cv-open data-cv-target=\"cvModal-" + second.getId() + "\"")))
                .andExpect(content().string(containsString("href=\"/employer/jobs/" + first.getJob().getId() + "/edit\"")))
                .andExpect(content().string(not(containsString("href=\"#cvModal-" + first.getId() + "\" data-cv-open data-cv-target=\"cvModal-" + second.getId() + "\""))));
    }

    @Test
    void employerDashboardLinksExactApplicationAndInternalJobsWhileKeepingValuesAsText() throws Exception {
        User employer = userRepository.findByEmail(EMPLOYER_EMAIL).orElseThrow();
        Long companyId = employer.getCompany().getId();
        Application recent = applicationRepository.findTop5ByJobCompanyIdOrderByAppliedAtDesc(companyId)
                .stream().findFirst().orElseThrow();
        Job focusJob = jobRepository.findTop3ByCompanyIdOrderByPostedAtDesc(companyId)
                .stream().findFirst().orElseThrow();
        String candidateName = recent.getSnapshotName() != null ? recent.getSnapshotName() : recent.getCandidate().getFullName();

        mockMvc.perform(asEmployer("/employer/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/dashboard"))
                .andExpect(content().string(containsString("href=\"/employer/candidates?jobId=" + recent.getJob().getId()
                        + "#cvModal-" + recent.getId() + "\">" + candidateName + "</a>")))
                .andExpect(content().string(not(containsString("href=\"/employer/applications/" + recent.getId() + "/interviews\">" + candidateName + "</a>"))))
                .andExpect(content().string(containsString("href=\"/employer/jobs/" + recent.getJob().getId() + "/edit\">" + recent.getJob().getTitle() + "</a>")))
                .andExpect(content().string(containsString("href=\"/employer/jobs/" + focusJob.getId() + "/edit\">" + focusJob.getTitle() + "</a>")))
                .andExpect(content().string(not(containsString(">" + recent.getStatusLabel() + "</a>"))))
                .andExpect(content().string(not(containsString(">" + focusJob.getDeadlineText() + "</a>"))))
                .andExpect(content().string(not(containsString("Phản hồi ứng viên trong 48 giờ"))))
                .andExpect(content().string(not(containsString("Đang tốt"))))
                .andExpect(content().string(not(containsString("tối đa 24 giờ"))));
    }

    @Test
    void interviewerWorkspaceAndFocusedDashboardRenderThroughThymeleaf() throws Exception {
        User interviewer = userRepository.findByEmail(INTERVIEWER_EMAIL).orElseThrow();
        Interview assigned = interviewRepository.findWorkspaceByInterviewerUserId(interviewer.getId())
                .stream().findFirst().orElseThrow();
        assigned.setLocation(null);
        assigned.setMeetingUrl("https://meet.example.test/interviews/" + assigned.getId());
        interviewRepository.saveAndFlush(assigned);

        mockMvc.perform(authenticatedGet("/employer/my-interviews", INTERVIEWER_EMAIL, "EMPLOYER"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/my-interviews"))
                .andExpect(content().string(containsString("Phỏng vấn của tôi")))
                .andExpect(content().string(containsString("href=\"/employer/applications/" + assigned.getApplication().getId() + "/interviews\"")))
                .andExpect(content().string(containsString("href=\"/employer/candidates?jobId="
                        + assigned.getApplication().getJob().getId() + "\">" + assigned.getApplication().getJob().getTitle() + "</a>")))
                .andExpect(content().string(not(containsString("href=\"/employer/jobs/" + assigned.getApplication().getJob().getId() + "/edit\""))))
                .andExpect(content().string(containsString(
                        "href=\"" + assigned.getMeetingUrl() + "\" target=\"_blank\" rel=\"noopener noreferrer\"")));

        mockMvc.perform(authenticatedGet("/employer/dashboard", INTERVIEWER_EMAIL, "EMPLOYER"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/dashboard"))
                .andExpect(content().string(containsString("Công việc phỏng vấn của tôi")))
                .andExpect(content().string(not(containsString("Tổng lượt xem"))));
    }

    @Test
    void employerJobPagesDoNotPromiseAnUnsupportedApprovalSla() throws Exception {
        mockMvc.perform(asEmployer("/employer/jobs"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("24 giờ"))));

        mockMvc.perform(asEmployer("/employer/jobs/new"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("24 giờ"))));
    }

    @Test
    void interviewPagesRenderThroughThymeleaf() throws Exception {
        User employer = userRepository.findByEmail(EMPLOYER_EMAIL).orElseThrow();
        Long companyId = employer.getCompany().getId();
        Application screening = companyApplication(companyId, ApplicationStatus.SCREENING);
        Application interviewing = companyApplication(companyId, ApplicationStatus.INTERVIEW);
        Interview interview = interviewRepository
                .findByApplicationOrderByRoundNumberAscScheduledAtAsc(interviewing)
                .stream().findFirst().orElseThrow();
        interview.setLocation(null);
        interview.setMeetingUrl("https://meet.example.test/interviews/" + interview.getId());
        interviewRepository.saveAndFlush(interview);

        mockMvc.perform(asEmployer("/employer/applications/" + screening.getId() + "/interview"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/interview-form"))
                .andExpect(content().string(containsString(
                        "/employer/applications/" + screening.getId() + "/interview")))
                .andExpect(content().string(not(containsString("/applications/null/interview"))));

        mockMvc.perform(asEmployer("/employer/applications/" + interviewing.getId() + "/interviews"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/interviews"))
                .andExpect(content().string(containsString(
                        "href=\"/employer/jobs/" + interviewing.getJob().getId() + "/edit\"")))
                .andExpect(content().string(not(containsString(">" + interview.getStatus().getLabel() + "</a>"))))
                .andExpect(content().string(not(containsString(">" + interview.getScheduledText() + "</a>"))))
                .andExpect(content().string(containsString(
                        "href=\"" + interview.getMeetingUrl() + "\" target=\"_blank\" rel=\"noopener noreferrer\"")));

        mockMvc.perform(asEmployer("/employer/interviews/" + interview.getId() + "/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/interview-form"));
    }

    @Test
    void evaluationAndOfferPagesRenderThroughThymeleaf() throws Exception {
        User employer = userRepository.findByEmail(EMPLOYER_EMAIL).orElseThrow();
        Application interviewing = companyApplication(employer.getCompany().getId(), ApplicationStatus.INTERVIEW);

        mockMvc.perform(asEmployer("/employer/applications/" + interviewing.getId() + "/evaluation"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/evaluation-form"));

        mockMvc.perform(asEmployer("/employer/applications/" + interviewing.getId() + "/offer"))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/offer-form"));
    }

    private Application companyApplication(Long companyId, ApplicationStatus status) {
        return applicationRepository.findAll().stream()
                .filter(a -> a.getStatus() == status)
                .filter(a -> belongsToCompany(a, companyId))
                .findFirst().orElseThrow();
    }

    private boolean belongsToCompany(Application application, Long companyId) {
        return application.getJob() != null
                && application.getJob().getCompany() != null
                && companyId.equals(application.getJob().getCompany().getId());
    }

    private MockHttpServletRequestBuilder asCandidate(String path) {
        return authenticatedGet(path, CANDIDATE_EMAIL, "CANDIDATE");
    }

    private MockHttpServletRequestBuilder asEmployer(String path) {
        return authenticatedGet(path, EMPLOYER_EMAIL, "EMPLOYER");
    }

    private MockHttpServletRequestBuilder authenticatedGet(String path, String username, String role) {
        return get(path)
                .with(SecurityMockMvcRequestPostProcessors.user(username).roles(role))
                .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L)
                .accept(MediaType.TEXT_HTML);
    }
}
