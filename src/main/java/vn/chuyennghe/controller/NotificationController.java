package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.NotificationService;
import vn.chuyennghe.service.UserService;

@Controller
@RequiredArgsConstructor
public class NotificationController {

    private final UserService userService;
    private final NotificationService notificationService;

    @GetMapping("/notifications")
    public String index(Authentication auth, Model model) {
        User me = userService.findByEmail(auth.getName());
        model.addAttribute("notifications", notificationService.latest(me));
        return "notifications/index";
    }

    @GetMapping("/notifications/unread-count")
    public ResponseEntity<Long> unreadCount(Authentication auth) {
        User me = userService.findByEmail(auth.getName());
        return ResponseEntity.ok(notificationService.unreadCount(me));
    }

    @PostMapping("/notifications/{id}/read")
    public String markRead(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        try {
            notificationService.markRead(id, userService.findByEmail(auth.getName()));
        } catch (IllegalArgumentException ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/read-all")
    public String markAllRead(Authentication auth) {
        notificationService.markAllRead(userService.findByEmail(auth.getName()));
        return "redirect:/notifications";
    }
}
