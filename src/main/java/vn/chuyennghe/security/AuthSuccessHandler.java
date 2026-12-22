package vn.chuyennghe.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.UserService;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class AuthSuccessHandler implements AuthenticationSuccessHandler {
    public static final String SECURITY_VERSION_SESSION_KEY = "AUTH_SECURITY_VERSION";
    private final UserService userService;
    private final AuthRateLimitService rateLimitService;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException, ServletException {
        rateLimitService.clearLoginFailures(AuthRateLimitService.loginKey(authentication.getName(), request));
        User authenticatedUser = userService.findByEmail(authentication.getName());
        request.getSession(true).setAttribute(SECURITY_VERSION_SESSION_KEY, authenticatedUser.getSecurityVersion());
        String role = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).findFirst().orElse("");
        if ("ROLE_CANDIDATE".equals(role)) {
            if (userService.needsCandidateOnboarding(authenticatedUser)) { response.sendRedirect("/candidate/onboarding"); return; }
        }
        if ("ROLE_EMPLOYER".equals(role) && !userService.canAccessEmployerOperations(authenticatedUser)) {
            response.sendRedirect("/employer/company");
            return;
        }
        String target = switch (role) { case "ROLE_ADMIN" -> "/admin"; case "ROLE_EMPLOYER" -> "/employer/dashboard"; default -> "/candidate/dashboard"; };
        response.sendRedirect(target);
    }
}
