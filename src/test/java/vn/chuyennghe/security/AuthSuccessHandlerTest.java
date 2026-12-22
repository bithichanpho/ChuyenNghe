package vn.chuyennghe.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.UserService;

import static org.mockito.Mockito.*;

class AuthSuccessHandlerTest {

    @Test
    void pendingEmployerLandsOnOnboardingStatusInsteadOfDashboard() throws Exception {
        UserService users = mock(UserService.class);
        AuthRateLimitService limiter = mock(AuthRateLimitService.class);
        AuthSuccessHandler handler = new AuthSuccessHandler(users, limiter);
        User employer = new User("employer@example.com", "hash", "Employer", Role.EMPLOYER);
        when(users.findByEmail("employer@example.com")).thenReturn(employer);
        when(users.canAccessEmployerOperations(employer)).thenReturn(false);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        HttpSession session = mock(HttpSession.class);
        when(request.getSession(true)).thenReturn(session);
        var authentication = new TestingAuthenticationToken("employer@example.com", "pw", "ROLE_EMPLOYER");

        handler.onAuthenticationSuccess(request, response, authentication);

        verify(response).sendRedirect("/employer/company");
        verify(response, never()).sendRedirect("/employer/dashboard");
    }

    @Test
    void activeEmployerStillLandsOnDashboard() throws Exception {
        UserService users = mock(UserService.class);
        AuthSuccessHandler handler = new AuthSuccessHandler(users, mock(AuthRateLimitService.class));
        User employer = new User("active@example.com", "hash", "Active", Role.EMPLOYER);
        when(users.findByEmail("active@example.com")).thenReturn(employer);
        when(users.canAccessEmployerOperations(employer)).thenReturn(true);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(request.getSession(true)).thenReturn(mock(HttpSession.class));
        var authentication = new TestingAuthenticationToken("active@example.com", "pw", "ROLE_EMPLOYER");

        handler.onAuthenticationSuccess(request, response, authentication);

        verify(response).sendRedirect("/employer/dashboard");
    }
}
