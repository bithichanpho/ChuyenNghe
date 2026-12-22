package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.util.SecureToken;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IEmailVerificationTokenRepository;
import vn.chuyennghe.repository.IUserRepository;

import java.time.*;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailVerificationServiceTest {
    @Test
    void rawTokenIsHashedForLockedLookupAndCanOnlyBeUsedOnce() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-02T03:00:00Z"), ZoneOffset.UTC);
        IEmailVerificationTokenRepository tokens = mock(IEmailVerificationTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        String raw = SecureToken.generate();
        User user = new User("u@example.com", "hash", "U", Role.CANDIDATE);
        EmailVerificationToken token = new EmailVerificationToken(); token.setUser(user);
        token.setToken(SecureToken.hash(raw)); token.setExpiresAt(LocalDateTime.now(clock).plusHours(1));
        when(tokens.findByTokenForUpdate(SecureToken.hash(raw))).thenReturn(Optional.of(token));
        EmailVerificationService service = new EmailVerificationService(tokens, users, mock(JavaMailSender.class),
                mock(NotificationService.class), clock);

        assertSame(user, service.verify(raw));
        assertTrue(user.isEmailVerified());
        assertNotNull(token.getUsedAt());
        assertThrows(BadRequestException.class, () -> service.verify(raw));
        verify(tokens, times(2)).findByTokenForUpdate(SecureToken.hash(raw));
    }

    @Test
    void malformedTokenDoesNotReachRepository() {
        IEmailVerificationTokenRepository tokens = mock(IEmailVerificationTokenRepository.class);
        EmailVerificationService service = new EmailVerificationService(tokens, mock(IUserRepository.class),
                mock(JavaMailSender.class), mock(NotificationService.class), Clock.systemUTC());
        assertThrows(BadRequestException.class, () -> service.verify("bad"));
        verifyNoInteractions(tokens);
    }

    @Test
    void verifyingPendingEmployerMakesMembershipRequestActionable() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-02T03:00:00Z"), ZoneOffset.UTC);
        IEmailVerificationTokenRepository tokens = mock(IEmailVerificationTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        User owner = new User("owner@example.com", "hash", "Owner", Role.EMPLOYER); owner.setId(1L);
        Company company = new Company(); company.setId(2L); company.setName("Acme"); company.setOwner(owner);
        User pending = new User("pending@example.com", "hash", "Pending", Role.EMPLOYER); pending.setId(3L);
        pending.setCompany(company); pending.setCompanyMembershipStatus(CompanyMembershipStatus.PENDING);
        String raw = SecureToken.generate();
        EmailVerificationToken token = new EmailVerificationToken(); token.setUser(pending);
        token.setToken(SecureToken.hash(raw)); token.setExpiresAt(LocalDateTime.now(clock).plusHours(1));
        when(tokens.findByTokenForUpdate(SecureToken.hash(raw))).thenReturn(Optional.of(token));
        EmailVerificationService service = new EmailVerificationService(tokens, users, mock(JavaMailSender.class),
                notifications, clock);

        service.verify(raw);

        assertTrue(pending.isEmailVerified());
        verify(notifications).notify(eq(owner), eq(NotificationType.ACCOUNT), anyString(),
                contains("Pending"), eq("/employer/company"));
    }
}
