package vn.chuyennghe.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;
import vn.chuyennghe.repository.IUserRepository;

import java.io.IOException;

/**
 * Chặn phiên đang đăng nhập của tài khoản bị tạm khoá NGAY từ request kế tiếp —
 * khoá tài khoản có hiệu lực tức thì, không chỉ kiểm tra tại thời điểm đăng nhập.
 */
@Component
@RequiredArgsConstructor
public class AccountStatusFilter extends OncePerRequestFilter {

    private final IUserRepository userRepository;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.startsWith("/assets/")
                || "/login".equals(path)
                || "/register".equals(path)
                || "/favicon.ico".equals(path)
                || "/error".equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            User user = userRepository.findByEmail(auth.getName()).orElse(null);
            HttpSession session = request.getSession(false);
            Object sessionVersion = session == null ? null : session.getAttribute(AuthSuccessHandler.SECURITY_VERSION_SESSION_KEY);
            boolean staleCredential = !(sessionVersion instanceof Number number)
                    || number.longValue() != (user == null ? -1 : user.getSecurityVersion());
            if (user == null || user.getStatus() == UserStatus.LOCKED || staleCredential) {
                SecurityContextHolder.clearContext();
                if (session != null) {
                    session.invalidate();
                }
                response.sendRedirect(request.getContextPath() + (user != null && user.getStatus() == UserStatus.LOCKED
                        ? "/login?locked=1" : "/login?session_expired=1"));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
