package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;
import jakarta.mail.internet.MimeMessage;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.chuyennghe.common.util.SecureToken;
import vn.chuyennghe.model.entity.PasswordResetToken;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IPasswordResetTokenRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.security.AuthRateLimitService;

import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
    private static void configureMail(PasswordResetService service) {
        ReflectionTestUtils.setField(service, "from", "mailer@example.com");
        ReflectionTestUtils.setField(service, "smtpUsername", "mailer@example.com");
        ReflectionTestUtils.setField(service, "smtpPassword", "secret");
        ReflectionTestUtils.setField(service, "publicBaseUrl", "https://example.com");
    }

    @Test
    void resetUsesHashedLookupMarksSingleUseAndRevokesExistingSessions() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-02T03:00:00Z"), ZoneOffset.UTC);
        IPasswordResetTokenRepository tokens = mock(IPasswordResetTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        String raw = SecureToken.generate();
        User user = new User("u@example.com", "old-hash", "U", Role.CANDIDATE); user.setSecurityVersion(7); user.setEmailVerified(true);
        PasswordResetToken token = new PasswordResetToken(); token.setUser(user);
        token.setToken(SecureToken.hash(raw)); token.setExpiresAt(LocalDateTime.now(clock).plusMinutes(5));
        when(tokens.findByTokenForUpdate(SecureToken.hash(raw))).thenReturn(Optional.of(token));
        when(tokens.findByToken(SecureToken.hash(raw))).thenReturn(Optional.of(token));
        when(encoder.encode("NewPassword123")).thenReturn("new-hash");
        PasswordResetService service = new PasswordResetService(tokens, users, encoder,
                mock(JavaMailSender.class), mock(AuthRateLimitService.class), mock(EmailVerificationService.class), clock);

        service.resetPassword(raw, "NewPassword123");

        verify(tokens).findByTokenForUpdate(SecureToken.hash(raw));
        verify(users).save(user);
        assertEquals("new-hash", user.getPassword());
        assertEquals(8, user.getSecurityVersion());
        assertNotNull(token.getUsedAt());
        assertFalse(service.isValid(raw));
    }

    @Test
    void resetDoesNotVerifyOrUnlockAccount() {
        Clock clock = Clock.fixed(Instant.parse("2026-10-02T03:00:00Z"), ZoneOffset.UTC);
        IPasswordResetTokenRepository tokens = mock(IPasswordResetTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        String raw = SecureToken.generate();
        User user = new User("locked@example.com", "old", "Locked", Role.CANDIDATE);
        user.setEmailVerified(true);
        user.setStatus(vn.chuyennghe.model.entity.UserStatus.LOCKED);
        PasswordResetToken token = new PasswordResetToken(); token.setUser(user);
        token.setToken(SecureToken.hash(raw)); token.setExpiresAt(LocalDateTime.now(clock).plusMinutes(5));
        when(tokens.findByTokenForUpdate(SecureToken.hash(raw))).thenReturn(Optional.of(token));
        when(encoder.encode("NewPassword123")).thenReturn("new");
        PasswordResetService service = new PasswordResetService(tokens, users, encoder,
                mock(JavaMailSender.class), mock(AuthRateLimitService.class), mock(EmailVerificationService.class), clock);

        service.resetPassword(raw, "NewPassword123");

        assertTrue(user.isEmailVerified());
        assertEquals(vn.chuyennghe.model.entity.UserStatus.LOCKED, user.getStatus());
    }

    @Test
    void malformedTokenFailsWithoutDatabaseLookup() {
        IPasswordResetTokenRepository tokens = mock(IPasswordResetTokenRepository.class);
        Clock clock = Clock.systemUTC();
        PasswordResetService service = new PasswordResetService(tokens, mock(IUserRepository.class),
                mock(PasswordEncoder.class), mock(JavaMailSender.class), mock(AuthRateLimitService.class),
                mock(EmailVerificationService.class), clock);
        assertFalse(service.isValid("x".repeat(1000)));
        verifyNoInteractions(tokens);
    }

    @Test
    void unknownEmailAndMailFailureBothReturnNormallyAndFailurePreservesOldToken() {
        IPasswordResetTokenRepository tokens = mock(IPasswordResetTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        AuthRateLimitService limiter = mock(AuthRateLimitService.class);
        JavaMailSender mail = mock(JavaMailSender.class);
        when(limiter.allowPasswordReset(anyString())).thenReturn(true);
        when(users.findByEmail("unknown@example.com")).thenReturn(Optional.empty());
        PasswordResetService service = new PasswordResetService(tokens, users, mock(PasswordEncoder.class), mail, limiter,
                mock(EmailVerificationService.class), Clock.systemUTC());
        configureMail(service);

        assertDoesNotThrow(() -> service.requestReset("unknown@example.com"));

        User known = new User("known@example.com", "hash", "Known", Role.CANDIDATE);
        known.setEmailVerified(true);
        PasswordResetToken oldToken = new PasswordResetToken();
        oldToken.setUser(known);
        oldToken.setToken(SecureToken.hash(SecureToken.generate()));
        oldToken.setExpiresAt(LocalDateTime.now().plusMinutes(20));
        when(users.findByEmail("known@example.com")).thenReturn(Optional.of(known));
        when(tokens.findByUser(known)).thenReturn(List.of(oldToken));
        when(mail.createMimeMessage()).thenReturn(mock(MimeMessage.class));
        doThrow(new MailSendException("smtp down")).when(mail).send(any(MimeMessage.class));

        assertDoesNotThrow(() -> service.requestReset("known@example.com"));
        verify(tokens).delete(argThat(token -> token != oldToken));
        verify(tokens, never()).delete(oldToken);
    }

    @Test
    void unverifiedAccountTriggersVerificationWithoutCreatingResetToken() {
        IPasswordResetTokenRepository tokens = mock(IPasswordResetTokenRepository.class);
        IUserRepository users = mock(IUserRepository.class);
        AuthRateLimitService limiter = mock(AuthRateLimitService.class);
        EmailVerificationService verification = mock(EmailVerificationService.class);
        User user = new User("pending@example.com", "hash", "Pending", Role.CANDIDATE);
        when(limiter.allowPasswordReset("pending@example.com")).thenReturn(true);
        when(users.findByEmail("pending@example.com")).thenReturn(Optional.of(user));
        PasswordResetService service = new PasswordResetService(tokens, users, mock(PasswordEncoder.class),
                mock(JavaMailSender.class), limiter, verification, Clock.systemUTC());

        service.requestReset("pending@example.com");

        verify(verification).issueAndSend(user);
        verify(tokens, never()).save(any());
    }
}
