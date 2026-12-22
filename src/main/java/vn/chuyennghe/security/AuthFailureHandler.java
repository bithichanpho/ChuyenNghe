package vn.chuyennghe.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import vn.chuyennghe.validation.ValidationPolicies;

@Component
@RequiredArgsConstructor
public class AuthFailureHandler implements AuthenticationFailureHandler {
    private final AuthRateLimitService rateLimitService;
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String email = request.getParameter("username");
        boolean allowed = rateLimitService.allowLoginFailure(AuthRateLimitService.loginKey(email, request));
        boolean invalidEmail = !ValidationPolicies.isValidEmail(email);
        if (!allowed) {
            response.sendRedirect(request.getContextPath() + "/login?rate_limited");
        } else if (invalidEmail) {
            response.sendRedirect(request.getContextPath() + "/login?email_error");
        } else {
            response.sendRedirect(request.getContextPath() + "/login?error");
        }
    }
}
