package vn.chuyennghe;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.annotation.DirtiesContext;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.model.entity.CompanyMembershipStatus;
import vn.chuyennghe.model.entity.CompanyMemberRole;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IOfferRepository;
import vn.chuyennghe.service.AuditLogService;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.ApplicationStatusHistory;
import vn.chuyennghe.model.entity.Interview;
import vn.chuyennghe.model.entity.Offer;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static vn.chuyennghe.security.AuthSuccessHandler.SECURITY_VERSION_SESSION_KEY;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityAndVisibilityIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired IUserRepository userRepository;
    @Autowired ICompanyRepository companyRepository;
    @Autowired IJobRepository jobRepository;
    @Autowired IApplicationRepository applicationRepository;
    @Autowired IApplicationStatusHistoryRepository statusHistoryRepository;
    @Autowired IInterviewRepository interviewRepository;
    @Autowired IOfferRepository offerRepository;
    @Autowired AuditLogService auditLogService;

    private Long hiddenCompanyId;
    private Long visibleCompanyId;
    private Long pendingJobId;
    private Long pendingEmployerId;
    private Long candidateId;
    private Long candidateBId;
    private Long activeJobId;

    @BeforeEach
    void setUp() {
        offerRepository.deleteAll();
        interviewRepository.deleteAll();
        statusHistoryRepository.deleteAll();
        applicationRepository.deleteAll();
        jobRepository.deleteAll();
        var existingCompanies = companyRepository.findAll();
        existingCompanies.forEach(company -> company.setOwner(null));
        companyRepository.saveAll(existingCompanies);
        var existingUsers = userRepository.findAll();
        existingUsers.forEach(user -> user.setCompany(null));
        userRepository.saveAll(existingUsers);
        userRepository.deleteAll();
        companyRepository.deleteAll();

        candidateId = saveUser("candidate@it.test", "Ứng viên Test", Role.CANDIDATE);
        candidateBId = saveUser("candidate-b@it.test", "Ứng viên B", Role.CANDIDATE);
        saveUser("employer@it.test", "Employer Test", Role.EMPLOYER);
        saveUser("admin@it.test", "Admin Test", Role.ADMIN);

        Company hidden = new Company();
        hidden.setName("Hidden Company");
        hidden.setVerified(false);
        companyRepository.save(hidden);
        hiddenCompanyId = hidden.getId();

        Company visible = new Company();
        visible.setName("Visible Company");
        visible.setVerified(true);
        companyRepository.save(visible);
        visibleCompanyId = visible.getId();

        User activeOwner = new User("active-owner@it.test", "hashed", "Active Owner", Role.EMPLOYER);
        activeOwner.setStatus(UserStatus.ACTIVE);
        activeOwner.setEmailVerified(true);
        activeOwner.setCompany(visible);
        activeOwner.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        activeOwner.setCompanyMemberRole(CompanyMemberRole.OWNER);
        userRepository.save(activeOwner);
        visible.setOwner(activeOwner);
        companyRepository.save(visible);
        Job activeJob = saveJob(visible, activeOwner, "Active Job For Removal");
        activeJob.setStatus(JobStatus.ACTIVE);
        activeJobId = jobRepository.save(activeJob).getId();

        User pendingEmployer = new User("pending-employer@it.test", "hashed", "Employer Chờ Duyệt", Role.EMPLOYER);
        pendingEmployer.setStatus(UserStatus.PENDING_VERIFICATION);
        pendingEmployer.setEmailVerified(true);
        pendingEmployer.setCompany(hidden);
        pendingEmployer.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        pendingEmployer.setCompanyMemberRole(CompanyMemberRole.OWNER);
        pendingEmployerId = userRepository.save(pendingEmployer).getId();
        hidden.setOwner(pendingEmployer);
        hidden.setSector("Công nghệ");
        hidden.setSizeLabel("10–50 nhân sự");
        hidden.setLocation("TP. Hồ Chí Minh");
        hidden.setFoundedYear("2020");
        hidden.setAbout("Thông tin công ty chưa xác minh dành cho Admin.");
        companyRepository.save(hidden);

        Job pending = new Job();
        pending.setCompany(hidden);
        pending.setTitle("Pending Admin Review");
        pending.setIndustry("Công nghệ thông tin");
        pending.setLocation("TP. Hồ Chí Minh");
        pending.setDescription("Mô tả đầy đủ dành cho quản trị viên");
        pending.setRequirements("Yêu cầu đầy đủ dành cho quản trị viên");
        pending.setStatus(JobStatus.PENDING_APPROVAL);
        pending.setCreatedBy(pendingEmployer);
        pendingJobId = jobRepository.save(pending).getId();

        User candidateA = userRepository.findById(candidateId).orElseThrow();
        User candidateB = userRepository.findById(candidateBId).orElseThrow();
        Application candidateHistory = saveApplication(candidateA, saveJob(hidden, pendingEmployer, "Job X của Candidate A"));
        candidateHistory.setStatus(ApplicationStatus.OFFER);
        applicationRepository.save(candidateHistory);
        saveStatus(candidateHistory, ApplicationStatus.SUBMITTED, ApplicationStatus.SCREENING, LocalDateTime.of(2026, 10, 1, 9, 0));
        saveStatus(candidateHistory, ApplicationStatus.SCREENING, ApplicationStatus.INTERVIEW, LocalDateTime.of(2026, 10, 2, 9, 0));
        saveStatus(candidateHistory, ApplicationStatus.INTERVIEW, ApplicationStatus.OFFER, LocalDateTime.of(2026, 10, 3, 9, 0));
        Interview interview = new Interview();
        interview.setApplication(candidateHistory);
        interview.setCreatedAt(LocalDateTime.of(2026, 10, 2, 10, 0));
        interview.setScheduledAt(LocalDateTime.of(2026, 10, 4, 10, 0));
        interviewRepository.save(interview);
        Offer offer = new Offer();
        offer.setApplication(candidateHistory);
        offer.setSalary(30);
        offer.setStartDate(LocalDate.of(2026, 11, 1));
        offer.setExpiresAt(LocalDateTime.of(2026, 10, 10, 23, 59));
        offer.setCreatedAt(LocalDateTime.of(2026, 10, 3, 10, 0));
        offer.setUpdatedAt(offer.getCreatedAt());
        offerRepository.save(offer);
        saveApplication(candidateA, saveJob(hidden, pendingEmployer, "Job Y của Candidate A"));
        saveApplication(candidateB, saveJob(hidden, userRepository.findByEmail("employer@it.test").orElseThrow(), "Job riêng của Candidate B"));
    }

    @Test
    @WithMockUser(username = "candidate@it.test", roles = "CANDIDATE")
    void candidateCannotEnterAdminArea() throws Exception {
        mockMvc.perform(get("/admin").sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "employer@it.test", roles = "EMPLOYER")
    void employerCannotEnterCandidateArea() throws Exception {
        mockMvc.perform(get("/candidate/dashboard").sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void adminCanEnterAdminArea() throws Exception {
        mockMvc.perform(get("/admin").sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void adminCanReadPendingJobDetail() throws Exception {
        mockMvc.perform(get("/admin/jobs/" + pendingJobId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Mô tả đầy đủ dành cho quản trị viên")))
                .andExpect(content().string(not(containsString("Gỡ tin đang hiển thị"))));
    }

    @Test
    @WithMockUser(username = "employer@it.test", roles = "EMPLOYER")
    void employerCannotReadAdminJobDetail() throws Exception {
        mockMvc.perform(get("/admin/jobs/" + pendingJobId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "candidate@it.test", roles = "CANDIDATE")
    void candidateCannotReadAdminJobDetail() throws Exception {
        mockMvc.perform(get("/admin/jobs/" + pendingJobId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/jobs/" + activeJobId + "/force-close")
                        .with(csrf()).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L))
                .andExpect(status().isForbidden());
    }

    @Test
    void pendingJobRemainsHiddenFromPublicDetail() throws Exception {
        mockMvc.perform(get("/jobs/" + pendingJobId).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void adminCanReadPendingEmployerAndUnverifiedCompanyDetail() throws Exception {
        mockMvc.perform(get("/admin/employers/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Employer Chờ Duyệt")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Thông tin công ty chưa xác minh dành cho Admin.")));
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void adminCanReadUnifiedCandidateAndCompanyDetails() throws Exception {
        mockMvc.perform(get("/admin/accounts/" + candidateId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ứng viên Test")))
                .andExpect(content().string(containsString("Lịch sử nghiệp vụ tuyển dụng")));
        mockMvc.perform(get("/admin/accounts/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Employer Chờ Duyệt")));

        mockMvc.perform(get("/admin/companies/" + hiddenCompanyId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hidden Company")))
                .andExpect(content().string(containsString("Employer Chờ Duyệt")));
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void candidateAndEmployerBusinessHistoryIsScopedToViewedAccount() throws Exception {
        mockMvc.perform(get("/admin/accounts/" + candidateId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Job X của Candidate A")))
                .andExpect(content().string(containsString("Job Y của Candidate A")))
                .andExpect(content().string(containsString("Chuyển trạng thái hồ sơ")))
                .andExpect(content().string(containsString("Đã lên lịch phỏng vấn")))
                .andExpect(content().string(containsString("Đã nhận đề nghị làm việc")))
                .andExpect(content().string(not(containsString("Job riêng của Candidate B"))));

        mockMvc.perform(get("/admin/accounts/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Job X của Candidate A")))
                .andExpect(content().string(containsString("Tin tuyển dụng đang phụ trách")))
                .andExpect(content().string(not(containsString("Tin tuyển dụng do tài khoản tạo"))))
                .andExpect(content().string(not(containsString("Job riêng của Candidate B"))));
    }

    @Test
    @WithMockUser(username = "candidate@it.test", roles = "CANDIDATE")
    void candidateCannotReadAdminAccountOrCompanyDetails() throws Exception {
        mockMvc.perform(get("/admin/accounts/" + candidateId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/companies/" + hiddenCompanyId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void adminListsUseInternalDrillDownLinks() throws Exception {
        mockMvc.perform(get("/admin").param("tab", "accounts")
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/accounts/" + candidateId)))
                .andExpect(content().string(containsString("/admin/companies/" + hiddenCompanyId)));

        mockMvc.perform(get("/admin").param("tab", "moderation")
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/jobs/" + pendingJobId)))
                .andExpect(content().string(containsString("/admin/companies/" + hiddenCompanyId)));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void detailActionsLockUnlockAndVerifyThroughExistingPostRoutes() throws Exception {
        mockMvc.perform(post("/admin/accounts/" + candidateId + "/lock").param("returnTo", "detail")
                        .with(csrf()).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(UserStatus.LOCKED,
                userRepository.findById(candidateId).orElseThrow().getStatus());
        mockMvc.perform(get("/admin/accounts/" + candidateId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("LOCK_ACCOUNT")))
                .andExpect(content().string(containsString("Admin Test")));

        mockMvc.perform(post("/admin/accounts/" + candidateId + "/unlock").param("returnTo", "detail")
                        .with(csrf()).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(UserStatus.ACTIVE,
                userRepository.findById(candidateId).orElseThrow().getStatus());

        mockMvc.perform(post("/admin/accounts/" + pendingEmployerId + "/verify").param("returnTo", "detail")
                        .with(csrf()).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(UserStatus.ACTIVE,
                userRepository.findById(pendingEmployerId).orElseThrow().getStatus());
        org.junit.jupiter.api.Assertions.assertTrue(companyRepository.findById(hiddenCompanyId).orElseThrow().isVerified());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void companyDetailIncludesMembershipAuditActions() throws Exception {
        User owner = userRepository.findByEmail("active-owner@it.test").orElseThrow();
        User member = userRepository.findByEmail("employer@it.test").orElseThrow();
        auditLogService.recordForCompany(owner, visibleCompanyId, "APPROVE_COMPANY_MEMBER", "USER", member.getId(), "PENDING", "ACTIVE", "Visible Company");
        auditLogService.recordForCompany(owner, visibleCompanyId, "CHANGE_COMPANY_MEMBER_ROLE", "USER", member.getId(), "RECRUITER", "INTERVIEWER", "Visible Company");
        auditLogService.recordForCompany(owner, visibleCompanyId, "REMOVE_COMPANY_MEMBER", "USER", member.getId(), "ACTIVE", "REMOVED", "Visible Company");
        owner.setCompany(companyRepository.findById(hiddenCompanyId).orElseThrow());
        userRepository.saveAndFlush(owner);

        mockMvc.perform(get("/admin/companies/" + visibleCompanyId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("APPROVE_COMPANY_MEMBER")))
                .andExpect(content().string(containsString("CHANGE_COMPANY_MEMBER_ROLE")))
                .andExpect(content().string(containsString("REMOVE_COMPANY_MEMBER")));

        mockMvc.perform(get("/admin/companies/" + hiddenCompanyId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("APPROVE_COMPANY_MEMBER"))))
                .andExpect(content().string(not(containsString("CHANGE_COMPANY_MEMBER_ROLE"))))
                .andExpect(content().string(not(containsString("REMOVE_COMPANY_MEMBER"))));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @WithMockUser(username = "admin@it.test", roles = "ADMIN")
    void activeAdminJobDetailCanReuseForceCloseAndRemovePublicVisibility() throws Exception {
        mockMvc.perform(get("/admin/jobs/" + activeJobId)
                .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Gỡ tin")))
                .andExpect(content().string(containsString("Lý do gỡ tin *")))
                .andExpect(content().string(containsString("required maxlength=\"1000\"")))
                .andExpect(content().string(containsString("data-required-message=\"Vui lòng nhập lý do gỡ tin.\"")));
        mockMvc.perform(get("/jobs/" + activeJobId).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L)
                        .accept(MediaType.TEXT_HTML)).andExpect(status().isOk());

        long version = jobRepository.findById(activeJobId).orElseThrow().getVersion();
        mockMvc.perform(post("/admin/jobs/" + activeJobId + "/force-close")
                        .param("reason", "Vi phạm nội dung").param("version", String.valueOf(version)).param("returnTo", "detail")
                        .with(csrf()).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L))
                .andExpect(status().is3xxRedirection());
        org.junit.jupiter.api.Assertions.assertEquals(JobStatus.CLOSED,
                jobRepository.findById(activeJobId).orElseThrow().getStatus());
        mockMvc.perform(get("/jobs/" + activeJobId).sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L)
                        .accept(MediaType.TEXT_HTML)).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "active-owner@it.test", roles = "EMPLOYER")
    void employerJobsLinksJobTitleToOwnedManagementRouteOnly() throws Exception {
        mockMvc.perform(get("/employer/jobs")
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/employer/jobs/" + activeJobId + "/edit")))
                .andExpect(content().string(not(containsString(">Đang hiển thị</a>"))))
                .andExpect(content().string(not(containsString(">1</a>"))))
                .andExpect(content().string(not(containsString("Bảng minh hoạ cho bản demo"))));
    }

    @Test
    @WithMockUser(username = "candidate@it.test", roles = "CANDIDATE")
    void candidateCannotReadAdminEmployerDetail() throws Exception {
        mockMvc.perform(get("/admin/employers/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "employer@it.test", roles = "EMPLOYER")
    void regularEmployerCannotReadAdminEmployerDetail() throws Exception {
        mockMvc.perform(get("/admin/employers/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/accounts/" + pendingEmployerId)
                        .sessionAttr(SECURITY_VERSION_SESSION_KEY, 0L).accept(MediaType.TEXT_HTML))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyVerifiedCompanyIsPublic() throws Exception {
        mockMvc.perform(get("/companies").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Hidden Company"))))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(org.hamcrest.Matchers.containsString("Visible Company")));
    }

    @Test
    void unverifiedCompanyDetailIsNotPublic() throws Exception {
        mockMvc.perform(get("/companies/" + hiddenCompanyId).accept(MediaType.TEXT_HTML))
                .andExpect(status().isNotFound());
    }

    private Long saveUser(String email, String name, Role role) {
        User u = new User(email, "hashed", name, role);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u).getId();
    }

    private Job saveJob(Company company, User creator, String title) {
        Job job = new Job();
        job.setCompany(company);
        job.setCreatedBy(creator);
        job.setTitle(title);
        job.setStatus(JobStatus.CLOSED);
        return jobRepository.save(job);
    }

    private Application saveApplication(User candidate, Job job) {
        Application application = new Application();
        application.setCandidate(candidate);
        application.setJob(job);
        return applicationRepository.save(application);
    }

    private void saveStatus(Application application, ApplicationStatus from, ApplicationStatus to, LocalDateTime time) {
        statusHistoryRepository.save(new ApplicationStatusHistory(application, from, to, null, time, null));
    }
}
