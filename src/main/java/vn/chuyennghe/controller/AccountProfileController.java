package vn.chuyennghe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.dto.request.AccountProfileRequest;
import vn.chuyennghe.dto.request.ChangePasswordRequest;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.FileStorageService;
import vn.chuyennghe.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

@Controller
@RequiredArgsConstructor
public class AccountProfileController {
    private final UserService userService;
    private final FileStorageService fileStorageService;

    private User me(Authentication auth) {
        return userService.findByEmail(auth.getName());
    }

    @GetMapping("/profile")
    public String profile(Authentication auth, Model model) {
        User user = me(auth);
        if (!model.containsAttribute("profileForm")) {
            AccountProfileRequest form = new AccountProfileRequest();
            form.setFullName(user.getFullName());
            model.addAttribute("profileForm", form);
        }
        if (!model.containsAttribute("passwordForm")) model.addAttribute("passwordForm", new ChangePasswordRequest());
        model.addAttribute("profileUser", user);
        return "profile/index";
    }

    @PostMapping("/profile/basic")
    public String updateBasic(@Valid @ModelAttribute("profileForm") AccountProfileRequest form,
                              BindingResult binding, Authentication auth, Model model,
                              RedirectAttributes ra) {
        User user = me(auth);
        if (binding.hasErrors()) {
            model.addAttribute("profileUser", user);
            if (!model.containsAttribute("passwordForm")) model.addAttribute("passwordForm", new ChangePasswordRequest());
            return "profile/index";
        }
        userService.updateBasicProfile(user, form);
        ra.addFlashAttribute("success", "Đã cập nhật thông tin tài khoản.");
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(@Valid @ModelAttribute("passwordForm") ChangePasswordRequest form,
                                 BindingResult binding, Authentication auth, Model model,
                                 RedirectAttributes ra, HttpServletRequest request) {
        User user = me(auth);
        if (binding.hasErrors()) {
            model.addAttribute("profileUser", user);
            if (!model.containsAttribute("profileForm")) {
                AccountProfileRequest profileForm = new AccountProfileRequest();
                profileForm.setFullName(user.getFullName());
                model.addAttribute("profileForm", profileForm);
            }
            return "profile/index";
        }
        try {
            userService.changePassword(user, form);
            SecurityContextHolder.clearContext();
            HttpSession session = request.getSession(false);
            if (session != null) session.invalidate();
        } catch (FieldValidationException ex) {
            binding.rejectValue(ex.getField(), "passwordError", ex.getMessage());
            model.addAttribute("profileUser", user);
            if (!model.containsAttribute("profileForm")) {
                AccountProfileRequest profileForm = new AccountProfileRequest();
                profileForm.setFullName(user.getFullName());
                model.addAttribute("profileForm", profileForm);
            }
            return "profile/index";
        } catch (IllegalArgumentException ex) {
            binding.reject("passwordError", ex.getMessage());
            model.addAttribute("profileUser", user);
            if (!model.containsAttribute("profileForm")) {
                AccountProfileRequest profileForm = new AccountProfileRequest();
                profileForm.setFullName(user.getFullName());
                model.addAttribute("profileForm", profileForm);
            }
            return "profile/index";
        }
        return "redirect:/login?password_changed=1";
    }

    @PostMapping("/profile/avatar")
    public String uploadAvatar(@RequestParam(required = false) MultipartFile avatar,
                               Authentication auth, Model model, RedirectAttributes ra) {
        User user = me(auth);
        try {
            userService.updateAvatar(user, avatar);
            ra.addFlashAttribute("success", "Đã cập nhật ảnh đại diện.");
            return "redirect:/profile";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("profileUser", user);
            AccountProfileRequest profileForm = new AccountProfileRequest();
            profileForm.setFullName(user.getFullName());
            model.addAttribute("profileForm", profileForm);
            model.addAttribute("passwordForm", new ChangePasswordRequest());
            model.addAttribute("avatarError", ex.getMessage());
            return "profile/index";
        }
    }

    @GetMapping("/profile/avatar")
    public ResponseEntity<Resource> avatar(Authentication auth) {
        User user = me(auth);
        if (!user.hasAvatar()) return ResponseEntity.notFound().build();
        Resource resource = fileStorageService.loadImage(user.getAvatarStoredPath());
        MediaType type = MediaType.IMAGE_JPEG;
        String name = resource.getFilename() == null ? "avatar.jpg" : resource.getFilename().toLowerCase();
        if (name.endsWith(".png")) type = MediaType.IMAGE_PNG;
        return ResponseEntity.ok().contentType(type).body(resource);
    }
}
