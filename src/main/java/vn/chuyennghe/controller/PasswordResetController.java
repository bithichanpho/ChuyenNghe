package vn.chuyennghe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.dto.request.ResetPasswordRequest;
import vn.chuyennghe.service.PasswordResetService;
import vn.chuyennghe.validation.ValidationPolicies;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Controller
@RequiredArgsConstructor
public class PasswordResetController {
    private final PasswordResetService passwordResetService;

    @GetMapping("/forgot-password")
    public String forgotPage(Model model) {
        if (!model.containsAttribute("email")) model.addAttribute("email", "");
        return "auth/forgot-password";
    }

    @PostMapping("/forgot-password")
    public String requestReset(@RequestParam(required = false) String email, Model model, RedirectAttributes ra) {
        String normalized = ValidationPolicies.normalizeEmail(email);
        if (!ValidationPolicies.isValidEmail(normalized)) {
            model.addAttribute("email", normalized);
            model.addAttribute("emailError", "Vui lòng nhập email đúng định dạng.");
            return "auth/forgot-password";
        }
        passwordResetService.requestReset(normalized);
        ra.addFlashAttribute("success", "Nếu email hợp lệ, hướng dẫn tiếp theo đã được gửi đến email của bạn.");
        return "redirect:/forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPage(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("token", token == null ? "" : token);
        if (!passwordResetService.isValid(token)) {
            model.addAttribute("formError", "Liên kết đặt lại mật khẩu không hợp lệ, đã hết hạn hoặc đã được sử dụng.");
        }
        if (!model.containsAttribute("form")) model.addAttribute("form", new ResetPasswordRequest());
        return "auth/reset-password";
    }

    @PostMapping("/reset-password")
    public String reset(@RequestParam(required = false) String token,
                        @Valid @ModelAttribute("form") ResetPasswordRequest form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes ra) {
        model.addAttribute("token", token == null ? "" : token);
        if (!passwordResetService.isValid(token)) {
            model.addAttribute("formError", "Liên kết đặt lại mật khẩu không hợp lệ, đã hết hạn hoặc đã được sử dụng.");
            return "auth/reset-password";
        }
        if (binding.hasErrors()) return "auth/reset-password";
        try {
            passwordResetService.resetPassword(token, form.getPassword());
            ra.addFlashAttribute("success", "Mật khẩu đã được đặt lại. Nếu tài khoản đang hoạt động, bạn có thể đăng nhập bằng mật khẩu mới.");
            return "redirect:/login?password_changed=1";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("formError", ex.getMessage());
            return "auth/reset-password";
        }
    }
}
