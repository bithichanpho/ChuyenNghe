package vn.chuyennghe.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import vn.chuyennghe.validation.ValidationPolicies;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.PasswordResetToken;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IPasswordResetTokenRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.security.AuthRateLimitService;
import vn.chuyennghe.common.util.SecureToken;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetService {
    private static final int TOKEN_MINUTES = 30;

    private final IPasswordResetTokenRepository tokenRepository;
    private final IUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final AuthRateLimitService authRateLimitService;
    private final EmailVerificationService emailVerificationService;
    private final Clock clock;

    @Value("${app.public-base-url:http://localhost:8080}")
    private String publicBaseUrl;

    @Value("${app.mail.password-reset.from:${spring.mail.username:}}")
    private String from;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    @Value("${spring.mail.password:}")
    private String smtpPassword;

    @Transactional
    public void requestReset(String email) {
        String normalized = ValidationPolicies.normalizeEmail(email);
        if (normalized.isBlank() || !authRateLimitService.allowPasswordReset(normalized)) return;

        User user = userRepository.findByEmail(normalized).orElse(null);
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()) return;

        if (!user.isEmailVerified()) {
            try {
                emailVerificationService.issueAndSend(user);
            } catch (RuntimeException ex) {
                log.error("Không thể gửi lại email xác minh tới {} từ flow quên mật khẩu", user.getEmail(), ex);
            }
            return;
        }

        if (!isConfigured()) {
            log.error("Chưa cấu hình Gmail SMTP cho password reset.");
            return;
        }

        java.util.List<PasswordResetToken> previousTokens = tokenRepository.findByUser(user);
        PasswordResetToken token = new PasswordResetToken();
        token.setUser(user);
        String rawToken = SecureToken.generate();
        token.setToken(SecureToken.hash(rawToken));
        token.setExpiresAt(LocalDateTime.now(clock).plusMinutes(TOKEN_MINUTES));
        tokenRepository.save(token);
        try {
            send(user, rawToken);
            previousTokens.forEach(tokenRepository::delete);
        } catch (MessagingException | MailException ex) {
            tokenRepository.delete(token);
            log.error("Không thể gửi email đặt lại mật khẩu tới {}", user.getEmail(), ex);
        }
    }

    @Transactional(readOnly = true)
    public boolean isValid(String rawToken) {
        return loadValid(rawToken, false) != null;
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = loadValid(rawToken, true);
        if (token == null) throw new BadRequestException("Liên kết đặt lại mật khẩu không hợp lệ, đã hết hạn hoặc đã được sử dụng.");
        User user = token.getUser();
        if (!user.isEmailVerified()) {
            throw new BadRequestException("Liên kết đặt lại mật khẩu không hợp lệ, đã hết hạn hoặc đã được sử dụng.");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setSecurityVersion(user.getSecurityVersion() + 1);
        userRepository.save(user);
        token.setUsedAt(LocalDateTime.now(clock));
        tokenRepository.save(token);
    }

    private PasswordResetToken loadValid(String rawToken, boolean forUse) {
        if (!SecureToken.hasValidFormat(rawToken)) return null;
        String hash = SecureToken.hash(rawToken);
        PasswordResetToken token = (forUse ? tokenRepository.findByTokenForUpdate(hash) : tokenRepository.findByToken(hash)).orElse(null);
        LocalDateTime now = LocalDateTime.now(clock);
        if (token == null || token.isUsed() || token.getExpiresAt() == null || !token.getExpiresAt().isAfter(now)) return null;
        if (token.getUser() == null || !token.getUser().isEmailVerified()) return null;
        return token;
    }

    private boolean isConfigured() {
        return from != null && !from.isBlank() && smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank();
    }

    private void send(User user, String rawToken) throws MessagingException, MailException {
        String link = publicBaseUrl.replaceAll("/$", "") + "/reset-password?token="
                + UriUtils.encodeQueryParam(rawToken, StandardCharsets.UTF_8);
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
        helper.setFrom(from);
        helper.setTo(user.getEmail());
        helper.setSubject("Đặt lại mật khẩu tài khoản Chuyện Nghề");
        helper.setText(html(user.getFullName(), link), true);
        mailSender.send(message);
    }

    private String html(String name, String link) {
        return """
                <!doctype html>
                <html lang="vi">
                <body style="font-family:Arial,sans-serif;line-height:1.6;color:#202124;background:#f7f7f5;padding:24px">
                  <div style="max-width:680px;margin:auto;background:#fff;border:1px solid #e8e8e4;border-radius:14px;padding:28px">
                    <div style="font-size:12px;color:#6b7280;margin-bottom:8px">CHUYỆN NGHỀ · BẢO MẬT</div>
                    <h2 style="margin:0 0 12px;color:#111827">Đặt lại mật khẩu</h2>
                    <p>Xin chào %s,</p>
                    <p>Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản Chuyện Nghề của bạn.</p>
                    <p><a href="%s" style="display:inline-block;background:#111827;color:#fff;padding:12px 18px;border-radius:8px;text-decoration:none">Đặt lại mật khẩu</a></p>
                    <p>Liên kết có hiệu lực trong %d phút và chỉ sử dụng được một lần.</p>
                    <p>Nếu bạn không gửi yêu cầu này, hãy bỏ qua email.</p>
                  </div>
                </body>
                </html>
                """.formatted(escape(name), link, TOKEN_MINUTES);
    }

    private String escape(String value) {
        if (value == null) return "bạn";
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }
}
