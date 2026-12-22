package vn.chuyennghe.controller;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.dto.request.ChangePasswordRequest;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.*;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RemainingFieldMappingTest {

    @Test
    void updateStatusBusinessErrorIsGlobalAndNotReasonField() {
        UserService users = mock(UserService.class);
        ApplicationService applications = mock(ApplicationService.class);
        EmployerController controller = employerController(users, applications);
        User employer = employer();
        Authentication auth = authentication(users, employer);
        doThrow(new BadRequestException("Không thể chuyển trạng thái này."))
                .when(applications).updateStatus(7L, vn.chuyennghe.model.entity.ApplicationStatus.SCREENING,
                        employer, "");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.updateStatus(7L, "SCREENING", null, "", auth, redirect);

        assertEquals("Không thể chuyển trạng thái này.", redirect.getFlashAttributes().get("error"));
        assertFalse(redirect.getFlashAttributes().containsKey("statusReasonFieldError"));
    }

    @Test
    void updateStatusBlankRejectionReasonMarksReasonField() {
        UserService users = mock(UserService.class);
        ApplicationService applications = mock(ApplicationService.class);
        EmployerController controller = employerController(users, applications);
        Authentication auth = authentication(users, employer());
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.updateStatus(7L, "REJECTED", null, " ", auth, redirect);

        assertNotNull(redirect.getFlashAttributes().get("statusReasonFieldError"));
        assertFalse(redirect.getFlashAttributes().containsKey("error"));
        verifyNoInteractions(applications);
    }

    @Test
    void declineInterviewBusinessErrorIsGlobalAndNotReasonField() {
        UserService users = mock(UserService.class);
        InterviewService interviews = mock(InterviewService.class);
        CandidateController controller = candidateController(users, interviews);
        User candidate = new User("candidate@example.com", "hash", "Candidate", Role.CANDIDATE);
        Authentication auth = authentication(users, candidate);
        doThrow(new BadRequestException("Lịch này không còn ở trạng thái có thể từ chối."))
                .when(interviews).declineByCandidate(9L, candidate, "Bận");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.declineInterview(9L, "Bận", auth, redirect);

        assertEquals("Lịch này không còn ở trạng thái có thể từ chối.", redirect.getFlashAttributes().get("error"));
        assertFalse(redirect.getFlashAttributes().containsKey("declineReasonError"));
    }

    @Test
    void declineInterviewBlankReasonMarksReasonField() {
        UserService users = mock(UserService.class);
        InterviewService interviews = mock(InterviewService.class);
        CandidateController controller = candidateController(users, interviews);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.declineInterview(9L, " ", mock(Authentication.class), redirect);

        assertNotNull(redirect.getFlashAttributes().get("declineReasonError"));
        assertFalse(redirect.getFlashAttributes().containsKey("error"));
        verifyNoInteractions(interviews);
    }

    @Test
    void changePasswordMapsCurrentAndNewPasswordFields() {
        UserService users = mock(UserService.class);
        User user = new User("user@example.com", "hash", "User", Role.CANDIDATE);
        Authentication auth = authentication(users, user);
        AccountProfileController controller = new AccountProfileController(users, mock(FileStorageService.class));

        ChangePasswordRequest currentForm = passwordForm();
        BeanPropertyBindingResult currentBinding = new BeanPropertyBindingResult(currentForm, "passwordForm");
        doThrow(new FieldValidationException("currentPassword", "Sai mật khẩu hiện tại."))
                .when(users).changePassword(user, currentForm);
        controller.changePassword(currentForm, currentBinding, auth, new ExtendedModelMap(), new RedirectAttributesModelMap(), mock(HttpServletRequest.class));
        assertTrue(currentBinding.hasFieldErrors("currentPassword"));
        assertFalse(currentBinding.hasFieldErrors("password"));

        ChangePasswordRequest newForm = passwordForm();
        BeanPropertyBindingResult newBinding = new BeanPropertyBindingResult(newForm, "passwordForm");
        doThrow(new FieldValidationException("password", "Mật khẩu mới phải khác mật khẩu hiện tại."))
                .when(users).changePassword(user, newForm);
        controller.changePassword(newForm, newBinding, auth, new ExtendedModelMap(), new RedirectAttributesModelMap(), mock(HttpServletRequest.class));
        assertTrue(newBinding.hasFieldErrors("password"));
        assertFalse(newBinding.hasFieldErrors("currentPassword"));
    }

    @Test
    void successfulPasswordChangeInvalidatesCurrentSessionAndUsesExplicitLoginMessageRoute() {
        UserService users = mock(UserService.class);
        User user = new User("user@example.com", "hash", "User", Role.CANDIDATE);
        Authentication auth = authentication(users, user);
        AccountProfileController controller = new AccountProfileController(users, mock(FileStorageService.class));
        ChangePasswordRequest form = passwordForm();
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(form, "passwordForm");
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(false)).thenReturn(session);
        SecurityContextHolder.getContext().setAuthentication(auth);

        String result = controller.changePassword(form, binding, auth, new ExtendedModelMap(),
                new RedirectAttributesModelMap(), request);

        assertEquals("redirect:/login?password_changed=1", result);
        verify(session).invalidate();
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void duplicateRegistrationEmailUsesTypedEmailField() {
        UserService users = mock(UserService.class);
        AuthController controller = new AuthController(users, mock(EmailVerificationService.class));
        RegisterRequest form = new RegisterRequest();
        form.setFullName("User"); form.setEmail("used@example.com");
        form.setPassword("12345678"); form.setConfirmPassword("12345678");
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(form, "form");
        doThrow(new FieldValidationException("email", "Nội dung thông báo không quyết định field."))
                .when(users).register(form);

        String view = controller.register(form, binding, "true", new ExtendedModelMap(), new RedirectAttributesModelMap());

        assertEquals("auth/register", view);
        assertTrue(binding.hasFieldErrors("email"));
    }

    private EmployerController employerController(UserService users, ApplicationService applications) {
        return new EmployerController(users, mock(JobService.class), applications, mock(CompanyService.class),
                mock(InterviewService.class), mock(OfferService.class), mock(FileStorageService.class),
                mock(CandidateEvaluationService.class), mock(CandidatePoolService.class),
                mock(RecruitmentAnalyticsService.class), Clock.systemDefaultZone());
    }

    private CandidateController candidateController(UserService users, InterviewService interviews) {
        return new CandidateController(users, mock(JobService.class), mock(ApplicationService.class),
                mock(CandidateProfileService.class), mock(SavedJobService.class), mock(FileStorageService.class),
                mock(OfferService.class), interviews, Clock.systemDefaultZone());
    }

    private Authentication authentication(UserService users, User user) {
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn("user@example.com");
        when(users.findByEmail("user@example.com")).thenReturn(user);
        return auth;
    }

    private User employer() {
        User user = new User("user@example.com", "hash", "Employer", Role.EMPLOYER);
        Company company = new Company(); company.setId(3L); user.setCompany(company);
        return user;
    }

    private ChangePasswordRequest passwordForm() {
        ChangePasswordRequest form = new ChangePasswordRequest();
        form.setCurrentPassword("current123"); form.setPassword("newPassword123");
        form.setConfirmPassword("newPassword123");
        return form;
    }
}
