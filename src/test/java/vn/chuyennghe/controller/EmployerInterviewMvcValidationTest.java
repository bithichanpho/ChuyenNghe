package vn.chuyennghe.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import vn.chuyennghe.common.exception.GlobalExceptionHandler;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.ApplicationService;
import vn.chuyennghe.service.CandidateEvaluationService;
import vn.chuyennghe.service.CandidatePoolService;
import vn.chuyennghe.service.CompanyService;
import vn.chuyennghe.service.FileStorageService;
import vn.chuyennghe.service.InterviewService;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.OfferService;
import vn.chuyennghe.service.RecruitmentAnalyticsService;
import vn.chuyennghe.service.UserService;

import java.time.LocalDateTime;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.hasKey;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class EmployerInterviewMvcValidationTest {

    private UserService userService;
    private ApplicationService applicationService;
    private InterviewService interviewService;
    private Authentication authentication;
    private GlobalExceptionHandler exceptionHandler;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        applicationService = mock(ApplicationService.class);
        interviewService = mock(InterviewService.class);
        EmployerController controller = new EmployerController(
                userService,
                mock(JobService.class),
                applicationService,
                mock(CompanyService.class),
                interviewService,
                mock(OfferService.class),
                mock(FileStorageService.class),
                mock(CandidateEvaluationService.class),
                mock(CandidatePoolService.class),
                mock(RecruitmentAnalyticsService.class),
                Clock.systemDefaultZone());
        exceptionHandler = spy(new GlobalExceptionHandler());
        mockMvc = standaloneSetup(controller).setControllerAdvice(exceptionHandler).build();

        authentication = mock(Authentication.class);
        User employer = mock(User.class);
        Company company = mock(Company.class);
        Application application = mock(Application.class);
        Job job = mock(Job.class);

        when(authentication.getName()).thenReturn("employer@example.com");
        when(userService.findByEmail("employer@example.com")).thenReturn(employer);
        when(employer.getCompany()).thenReturn(company);
        when(company.getId()).thenReturn(9L);
        when(application.getId()).thenReturn(1L);
        when(application.getStatus()).thenReturn(ApplicationStatus.SCREENING);
        when(application.getSnapshotName()).thenReturn("Ứng viên thử nghiệm");
        when(application.getJob()).thenReturn(job);
        when(job.getCompany()).thenReturn(company);
        when(job.getTitle()).thenReturn("Java Developer");
        when(applicationService.findByIdForCompanyView(1L, employer)).thenReturn(application);
        when(applicationService.findByIdForCompany(1L, employer)).thenReturn(application);
        when(userService.activeInterviewers(9L)).thenReturn(java.util.List.of());
    }

    @Test
    void emptyScheduledAtReachesControllerAndReturnsFieldError() throws Exception {
        performInvalid("", "60", "5", "OFFICE", "Quận 1")
                .andExpect(model().attribute("fieldErrors",
                        hasEntry("scheduledAt", "Vui lòng chọn thời gian phỏng vấn.")));
        verifyNoFormatHandler();
    }

    @Test
    void malformedScheduledAtReachesControllerAndReturnsFieldError() throws Exception {
        performInvalid("02/10/2026 20:00", "60", "5", "OFFICE", "Quận 1")
                .andExpect(model().attribute("fieldErrors", hasKey("scheduledAt")));
        verifyNoFormatHandler();
    }

    @Test
    void malformedDurationReachesControllerAndReturnsFieldError() throws Exception {
        performInvalid(futureTime(), "not-a-number", "5", "OFFICE", "Quận 1")
                .andExpect(model().attribute("fieldErrors",
                        hasEntry("durationMinutes", "Thời lượng phỏng vấn không đúng định dạng.")));
        verifyNoFormatHandler();
    }

    @Test
    void malformedInterviewerReachesControllerAndReturnsFieldError() throws Exception {
        performInvalid(futureTime(), "60", "not-an-id", "OFFICE", "Quận 1")
                .andExpect(model().attribute("fieldErrors",
                        hasEntry("interviewerUserId", "Người phỏng vấn không hợp lệ. Vui lòng chọn lại.")));
        verifyNoFormatHandler();
    }

    @Test
    void severalInvalidFieldsAreReturnedTogether() throws Exception {
        performInvalid("bad-date", "bad-duration", "bad-user", "", "")
                .andExpect(model().attribute("fieldErrors", hasKey("scheduledAt")))
                .andExpect(model().attribute("fieldErrors", hasKey("durationMinutes")))
                .andExpect(model().attribute("fieldErrors", hasKey("interviewerUserId")))
                .andExpect(model().attribute("fieldErrors", hasKey("locationType")));
        verifyNoFormatHandler();
    }

    @Test
    void validMvcRequestCallsScheduleService() throws Exception {
        mockMvc.perform(post("/employer/applications/1/interview")
                        .principal(authentication)
                        .param("scheduledAt", futureTime())
                        .param("durationMinutes", "60")
                        .param("roundTitle", "Vòng kỹ thuật")
                        .param("locationType", "OFFICE")
                        .param("officeAddress", "Quận 1")
                        .param("interviewerUserId", "5")
                        .param("note", "Chuẩn bị laptop"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/employer/candidates"));

        verify(interviewService).schedule(eq(1L), any(User.class), any(LocalDateTime.class), eq(60),
                eq("Vòng kỹ thuật"), eq("Quận 1"), isNull(), eq(5L), eq("Chuẩn bị laptop"));
        verifyNoFormatHandler();
    }

    @Test
    void malformedPathVariableIsTheMvcTypeMismatchAndIsNotMislabelledAsAFormField() throws Exception {
        mockMvc.perform(post("/employer/applications/not-a-number/interview")
                        .principal(authentication)
                        .header("Referer", "http://localhost/employer/candidates"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/employer/candidates"))
                .andExpect(flash().attribute("error",
                        "Dữ liệu gửi lên chưa đúng định dạng. Vui lòng kiểm tra trường vừa nhập."))
                .andExpect(flash().attribute("fieldErrors", hasKey("id")));

        verify(exceptionHandler).handleFormatError(any(), any(), any(), any(), any());
        verifyNoInteractions(interviewService);
    }

    @Test
    void interviewGetPreservesFieldErrorsFromFlashMap() throws Exception {
        Map<String, String> fieldErrors = Map.of("scheduledAt", "Ngày/giờ không đúng định dạng.");

        mockMvc.perform(get("/employer/applications/1/interview")
                        .principal(authentication)
                        .flashAttr("fieldErrors", fieldErrors))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/interview-form"))
                .andExpect(model().attribute("applicationId", 1L))
                .andExpect(model().attribute("interviewFormAction", "/employer/applications/1/interview"))
                .andExpect(model().attribute("fieldErrors", fieldErrors));
    }

    private org.springframework.test.web.servlet.ResultActions performInvalid(
            String scheduledAt, String duration, String interviewerId,
            String locationType, String officeAddress) throws Exception {
        return mockMvc.perform(post("/employer/applications/1/interview")
                        .principal(authentication)
                        .param("scheduledAt", scheduledAt)
                        .param("durationMinutes", duration)
                        .param("roundTitle", "Vòng kỹ thuật")
                        .param("locationType", locationType)
                        .param("officeAddress", officeAddress)
                        .param("interviewerUserId", interviewerId))
                .andExpect(status().isOk())
                .andExpect(view().name("employer/interview-form"))
                .andExpect(model().attribute("error", "Vui lòng kiểm tra các trường được đánh dấu."));
    }

    private void verifyNoFormatHandler() throws Exception {
        verify(exceptionHandler, never()).handleFormatError(any(), any(), any(), any(), any());
    }

    private String futureTime() {
        return LocalDateTime.now().plusDays(2).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
    }
}
