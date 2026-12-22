package vn.chuyennghe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.service.UserService;
import vn.chuyennghe.service.EmailVerificationService;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.validation.ValidationPolicies;

/**
 * Đăng nhập (xử lý bởi Spring Security) + đăng ký tài khoản.
 */
@Controller
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final EmailVerificationService emailVerificationService;

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String error,
                            @RequestParam(required = false) String email_error,
                            @RequestParam(required = false) String locked,
                            @RequestParam(required = false) String rate_limited,
                            @RequestParam(required = false) String session_expired,
                            @RequestParam(required = false) String password_changed,
                            Model model) {
        if (error != null) {
            model.addAttribute("loginError", "Email hoặc mật khẩu chưa đúng, tài khoản đang bị khoá, hoặc email chưa được xác minh. Nếu vừa đăng ký, hãy kiểm tra Gmail rồi bấm liên kết xác minh.");
        }
        if (email_error != null) {
            model.addAttribute("loginEmailError", "Vui lòng nhập email đúng định dạng.");
        }
        if (rate_limited != null) {
            model.addAttribute("lockedNotice", "Bạn đã thử đăng nhập quá nhiều lần. Vui lòng chờ khoảng 10 phút trước khi thử lại.");
        }
        if (locked != null) {
            model.addAttribute("lockedNotice", "Tài khoản của bạn đã bị tạm khoá trong lúc đang đăng nhập. Vui lòng liên hệ quản trị viên để được hỗ trợ.");
        }
        if (session_expired != null) {
            model.addAttribute("lockedNotice", "Mật khẩu tài khoản vừa thay đổi. Vui lòng đăng nhập lại.");
        }
        if (password_changed != null) {
            model.addAttribute("success", "Mật khẩu đã được thay đổi. Vui lòng đăng nhập lại.");
        }
        return "auth/login";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("form", new RegisterRequest());
        return "auth/register";
    }

    @GetMapping("/verify-email")
    public String verifyEmail(@RequestParam String token, RedirectAttributes ra) {
        try {
            emailVerificationService.verify(token);
            ra.addFlashAttribute("success", "Email đã được xác minh thành công. Bạn có thể đăng nhập ngay bây giờ.");
            return "redirect:/login";
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/verify-email/pending";
        }
    }

    @GetMapping("/verify-email/pending")
    public String verifyPending(@RequestParam(required = false) String email, Model model) {
        model.addAttribute("email", email == null ? "" : email);
        return "auth/verify-email";
    }

    @PostMapping("/verify-email/resend")
    public String resendVerification(@RequestParam(required = false) String email, RedirectAttributes ra) {
        String normalized = ValidationPolicies.normalizeEmail(email);
        if (!ValidationPolicies.isValidEmail(normalized)) {
            ra.addFlashAttribute("error", "Vui lòng nhập email đúng định dạng.");
            return "redirect:/verify-email/pending";
        }
        try {
            userService.resendVerification(normalized);
        } catch (IllegalArgumentException ex) {
            // Phản hồi công khai luôn giống nhau để không tiết lộ tài khoản có tồn tại hay không.
        }
        ra.addFlashAttribute("success", "Nếu tài khoản chưa xác minh, hệ thống đã gửi lại email xác minh. Hãy kiểm tra Gmail và cả thư Spam.");
        return "redirect:/verify-email/pending?email=" + java.net.URLEncoder.encode(normalized, java.nio.charset.StandardCharsets.UTF_8);
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterRequest form,
                           BindingResult binding,
                           @RequestParam(required = false) String termsAccepted,
                           org.springframework.ui.Model model,
                           RedirectAttributes ra) {
        boolean accepted = termsAccepted != null && ("on".equalsIgnoreCase(termsAccepted) || "true".equalsIgnoreCase(termsAccepted) || "1".equals(termsAccepted));
        model.addAttribute("termsAccepted", accepted);
        if (!accepted) {
            model.addAttribute("termsError", "Bạn cần đồng ý với Điều khoản dịch vụ và Chính sách quyền riêng tư.");
        }
        if (binding.hasErrors() || !accepted) {
            return "auth/register";
        }
        try {
            userService.register(form);
        } catch (FieldValidationException ex) {
            binding.rejectValue(ex.getField(), "registerError", ex.getMessage());
            return "auth/register";
        } catch (IllegalArgumentException ex) {
            binding.reject("registerError", ex.getMessage() == null ? "Thông tin đăng ký chưa hợp lệ." : ex.getMessage());
            return "auth/register";
        }
        ra.addFlashAttribute("success", "Tài khoản đã được tạo. Hãy mở Gmail và bấm liên kết xác minh trước khi đăng nhập.");
        return "redirect:/verify-email/pending?email=" + java.net.URLEncoder.encode(form.getEmail(), java.nio.charset.StandardCharsets.UTF_8);
    }
}
