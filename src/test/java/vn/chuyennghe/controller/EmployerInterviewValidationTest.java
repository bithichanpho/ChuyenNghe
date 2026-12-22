package vn.chuyennghe.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.model.entity.Application;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmployerInterviewValidationTest {

    private UserService userService;
    private ApplicationService applicationService;
    private InterviewService interviewService;
    private EmployerController controller;
    private Authentication authentication;
    private User employer;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        applicationService = mock(ApplicationService.class);
        interviewService = mock(InterviewService.class);
        controller = new EmployerController(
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

        authentication = mock(Authentication.class);
        employer = mock(User.class);
        when(authentication.getName()).thenReturn("employer@example.com");
        when(userService.findByEmail("employer@example.com")).thenReturn(employer);

        Application application = mock(Application.class);
        Job job = mock(Job.class);
        Company company = mock(Company.class);
        when(application.getSnapshotName()).thenReturn("Ứng viên thử nghiệm");
        when(application.getJob()).thenReturn(job);
        when(job.getCompany()).thenReturn(company);
        when(company.getId()).thenReturn(9L);
        when(job.getTitle()).thenReturn("Java Developer");
        when(applicationService.findByIdForCompanyView(1L, employer)).thenReturn(application);
        when(applicationService.findByIdForCompany(1L, employer)).thenReturn(application);
        when(userService.activeInterviewers(9L)).thenReturn(java.util.List.of());
    }

    @Test
    void missingTimeMarksScheduledAt() {
        Map<String, String> errors = submitInvalid("", "60", "5", "OFFICE", "Quận 1");

        assertEquals("Vui lòng chọn thời gian phỏng vấn.", errors.get("scheduledAt"));
        assertFalse(errors.containsKey("durationMinutes"));
    }

    @Test
    void pastTimeOnlyMarksScheduledAt() {
        String past = LocalDateTime.now().minusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        Map<String, String> errors = submitInvalid(past, "60", "5", "OFFICE", "Quận 1");

        assertEquals(1, errors.size());
        assertEquals("Thời gian phỏng vấn phải ở tương lai.", errors.get("scheduledAt"));
    }

    @Test
    void missingDurationMarksDurationField() {
        Map<String, String> errors = submitInvalid(futureTime(), "", "5", "OFFICE", "Quận 1");

        assertEquals("Vui lòng chọn thời lượng phỏng vấn.", errors.get("durationMinutes"));
    }

    @Test
    void malformedDurationMarksDurationFieldInsteadOfThrowingTypeMismatch() {
        Map<String, String> errors = submitInvalid(futureTime(), "abc", "5", "OFFICE", "Quận 1");

        assertEquals("Thời lượng phỏng vấn không đúng định dạng.", errors.get("durationMinutes"));
    }

    @Test
    void missingInterviewerMarksInterviewerField() {
        Map<String, String> errors = submitInvalid(futureTime(), "60", "", "OFFICE", "Quận 1");

        assertEquals("Vui lòng chọn người phỏng vấn.", errors.get("interviewerUserId"));
    }

    @Test
    void malformedDateAndSeveralMissingValuesReturnEveryFieldError() {
        Map<String, String> errors = submitInvalid("02/10/2026 20:00", "bad", "bad", "", "");

        assertTrue(errors.keySet().containsAll(java.util.Set.of(
                "scheduledAt", "durationMinutes", "interviewerUserId", "locationType")));
        verifyNoInteractions(interviewService);
    }

    @Test
    void validFormKeepsExistingScheduleBehavior() {
        ExtendedModelMap model = new ExtendedModelMap();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.saveInterview(1L, futureTime(), "60", "Vòng kỹ thuật",
                "OFFICE", "Quận 1", "", "", "5", "Chuẩn bị laptop",
                authentication, model, redirect);

        assertEquals("redirect:/employer/candidates", view);
        verify(interviewService).schedule(eq(1L), eq(employer), any(LocalDateTime.class), eq(60),
                eq("Vòng kỹ thuật"), eq("Quận 1"), eq(""), eq(5L), eq("Chuẩn bị laptop"));
    }

    @Test
    void nonFieldBusinessErrorRemainsAFormToast() {
        doThrow(new BadRequestException("Ứng viên không còn tồn tại."))
                .when(interviewService).schedule(anyLong(), any(), any(), anyInt(), any(), any(), any(), anyLong(), any());
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.saveInterview(1L, futureTime(), "60", "Vòng kỹ thuật",
                "OFFICE", "Quận 1", "", "", "5", "",
                authentication, new ExtendedModelMap(), redirect);

        assertEquals("redirect:/employer/applications/1/interview", view);
        assertEquals("Ứng viên không còn tồn tại.", redirect.getFlashAttributes().get("error"));
        assertFalse(redirect.getFlashAttributes().containsKey("fieldErrors"));
    }

    @Test
    void typedScheduleConflictMarksScheduledAtWithoutParsingMessage() {
        doThrow(new FieldValidationException("scheduledAt", "Nội dung có thể thay đổi."))
                .when(interviewService).schedule(anyLong(), any(), any(), anyInt(), any(), any(), any(), anyLong(), any());
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.saveInterview(1L, futureTime(), "60", "Vòng kỹ thuật",
                "OFFICE", "Quận 1", "", "", "5", "",
                authentication, model, new RedirectAttributesModelMap());

        assertEquals("employer/interview-form", view);
        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) model.get("fieldErrors");
        assertEquals("Nội dung có thể thay đổi.", errors.get("scheduledAt"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> submitInvalid(String scheduledAt, String duration, String interviewerId,
                                              String locationType, String officeAddress) {
        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.saveInterview(1L, scheduledAt, duration, "Vòng kỹ thuật",
                locationType, officeAddress, "", "", interviewerId, "",
                authentication, model, new RedirectAttributesModelMap());

        assertEquals("employer/interview-form", view);
        assertEquals("Vui lòng kiểm tra các trường được đánh dấu.", model.get("error"));
        return (Map<String, String>) model.get("fieldErrors");
    }

    private String futureTime() {
        return LocalDateTime.now().plusDays(2).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
    }
}
