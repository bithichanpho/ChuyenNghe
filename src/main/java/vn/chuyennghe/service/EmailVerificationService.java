package vn.chuyennghe.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriUtils;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.EmailVerificationToken;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IEmailVerificationTokenRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.common.util.SecureToken;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;

/** Gửi email xác minh và kích hoạt emailVerified cho tài khoản. */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailVerificationService {

	private static final int TOKEN_HOURS = 24;

	private final IEmailVerificationTokenRepository tokenRepository;
	private final IUserRepository userRepository;
	private final JavaMailSender mailSender;
	private final NotificationService notificationService;
	private final Clock clock;

	@Value("${app.mail.verification.from:${spring.mail.username:}}")
	private String from;

	@Value("${spring.mail.username:}")
	private String smtpUsername;

	@Value("${spring.mail.password:}")
	private String smtpPassword;

	@Value("${app.public-base-url:http://localhost:8080}")
	private String publicBaseUrl;

	@Transactional
	public void issueAndSend(User user) {
		if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
			throw new BadRequestException("Không thể gửi email xác minh vì tài khoản chưa có địa chỉ email.");
		}
		if (user.isEmailVerified()) {
			return;
		}

		tokenRepository.deleteByUser(user);
		EmailVerificationToken token = new EmailVerificationToken();
		token.setUser(user);
		String rawToken = SecureToken.generate();
		token.setToken(SecureToken.hash(rawToken));
		token.setExpiresAt(LocalDateTime.now(clock).plusHours(TOKEN_HOURS));
		tokenRepository.save(token);

		send(user, rawToken);
	}

	@Transactional
	public User verify(String rawToken) {
		if (!SecureToken.hasValidFormat(rawToken)) {
			throw new BadRequestException("Liên kết xác minh email không hợp lệ.");
		}
		EmailVerificationToken token = tokenRepository.findByTokenForUpdate(SecureToken.hash(rawToken))
				.orElseThrow(() -> new BadRequestException("Liên kết xác minh email không tồn tại hoặc đã hết hạn."));
		LocalDateTime now = LocalDateTime.now(clock);
		if (token.isUsed() || token.getExpiresAt() == null || !token.getExpiresAt().isAfter(now)) {
			throw new BadRequestException("Liên kết xác minh email đã hết hạn hoặc đã được sử dụng.");
		}

		User user = token.getUser();
		user.setEmailVerified(true);
		user.setEmailVerifiedAt(now);
		userRepository.save(user);
		token.setUsedAt(now);
		if (user.isEmployer() && user.getCompany() != null
				&& user.getCompanyMembershipStatus() == vn.chuyennghe.model.entity.CompanyMembershipStatus.PENDING
				&& user.getCompany().getOwner() != null) {
			notificationService.notify(user.getCompany().getOwner(), vn.chuyennghe.model.entity.NotificationType.ACCOUNT,
					"Có yêu cầu tham gia công ty",
					user.getFullName() + " muốn tham gia “" + user.getCompany().getName() + "”. Hãy kiểm tra và phê duyệt thành viên.",
					"/employer/company");
		}
		return user;
	}

	@Transactional(readOnly = true)
	public boolean isConfigured() {
		return notBlank(from) && notBlank(smtpUsername) && notBlank(smtpPassword);
	}

	private static boolean notBlank(String value) {
		return value != null && !value.isBlank();
	}

	private void send(User user, String rawToken) {
		if (!isConfigured()) {
			log.error("Chưa cấu hình Gmail SMTP: spring.mail.username/password đang trống. "
					+ "Hãy chạy với profile 'local' hoặc đặt biến môi trường MAIL_USERNAME, MAIL_PASSWORD (App Password).");
			throw new BadRequestException(
					"Hệ thống chưa cấu hình Gmail SMTP nên chưa gửi được email xác minh. Vui lòng liên hệ quản trị viên.");
		}
		String link = publicBaseUrl.replaceAll("/$", "") + "/verify-email?token="
				+ UriUtils.encodeQueryParam(rawToken, StandardCharsets.UTF_8);
		try {
			MimeMessage message = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
			helper.setFrom(from);
			helper.setTo(user.getEmail());
			helper.setSubject("Xác minh email tài khoản Chuyện Nghề");
			helper.setText(html(user.getFullName(), link), true);
			mailSender.send(message);
		} catch (MessagingException | MailException ex) {
			log.error("Không thể gửi email xác minh tới {}", user.getEmail(), ex);
			throw new BadRequestException(
					"Không thể gửi email xác minh lúc này. Hãy kiểm tra cấu hình Gmail SMTP rồi thử gửi lại.");
		}
	}

	private String html(String name, String link) {
		return """
				<!doctype html>
				<html lang="vi">
				<body style="font-family:Arial,sans-serif;line-height:1.6;color:#202124">
				  <h2>Xác minh email tài khoản Chuyện Nghề</h2>
				  <p>Xin chào %s,</p>
				  <p>Cảm ơn bạn đã đăng ký tài khoản. Hãy bấm nút bên dưới để xác minh email trước khi đăng nhập.</p>
				  <p><a href="%s" style="display:inline-block;background:#111827;color:#fff;padding:12px 18px;border-radius:8px;text-decoration:none">Xác minh email</a></p>
				  <p>Liên kết có hiệu lực trong %d giờ và chỉ sử dụng được một lần.</p>
				  <p>Nếu bạn không đăng ký tài khoản, có thể bỏ qua email này.</p>
				</body>
				</html>
				"""
				.formatted(escape(name), link, TOKEN_HOURS);
	}

	private String escape(String value) {
		if (value == null)
			return "bạn";
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}
}
