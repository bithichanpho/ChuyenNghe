package vn.chuyennghe.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IUserRepository;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountStatusFilterTest {
    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    @Test
    void passwordResetSecurityVersionInvalidatesOldSessionOnNextRequest() throws Exception {
        IUserRepository users = mock(IUserRepository.class);
        User user = new User("user@example.com", "hash", "User", Role.CANDIDATE);
        user.setSecurityVersion(2);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        var authentication = UsernamePasswordAuthenticationToken.authenticated(user.getEmail(), "n/a", List.of());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/candidate/dashboard");
        request.getSession().setAttribute(AuthSuccessHandler.SECURITY_VERSION_SESSION_KEY, 1L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        var chain = mock(jakarta.servlet.FilterChain.class);

        new AccountStatusFilter(users).doFilter(request, response, chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("/login?session_expired=1", response.getRedirectedUrl());
        verifyNoInteractions(chain);
    }
}
