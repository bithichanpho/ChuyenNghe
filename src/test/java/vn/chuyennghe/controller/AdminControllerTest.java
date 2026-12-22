package vn.chuyennghe.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class AdminControllerTest {
    private UserService users;
    private JobService jobs;
    private AdminController controller;
    private Authentication authentication;
    private RedirectAttributes redirectAttributes;

    @BeforeEach
    void setUp() {
        users = mock(UserService.class);
        jobs = mock(JobService.class);
        controller = new AdminController(users, jobs, mock(AuditLogService.class),
                mock(AdminReadService.class), mock(FileStorageService.class));
        authentication = mock(Authentication.class);
        redirectAttributes = mock(RedirectAttributes.class);
        User admin = new User("admin@test.local", "hashed", "Admin", Role.ADMIN);
        admin.setId(99L);
        when(authentication.getName()).thenReturn(admin.getEmail());
        when(users.findByEmail(admin.getEmail())).thenReturn(admin);
    }

    @Test
    void accountActionsReuseUserServiceAndCanReturnToDetail() {
        assertEquals("redirect:/admin/accounts/7", controller.lockAccount(7L, "detail", authentication, redirectAttributes));
        assertEquals("redirect:/admin/accounts/7", controller.unlockAccount(7L, "detail", authentication, redirectAttributes));
        assertEquals("redirect:/admin/accounts/7", controller.verifyAccount(7L, "detail", authentication, redirectAttributes));

        verify(users).lockAccount(7L, 99L);
        verify(users).unlockAccount(7L, 99L);
        verify(users).verifyAccount(7L, 99L);
    }

    @Test
    void forceCloseMapsOnlyReasonFieldValidationToReasonError() {
        User admin = users.findByEmail("admin@test.local");
        doThrow(new FieldValidationException("reason", "Vui lòng nhập lý do gỡ tin."))
                .when(jobs).forceClose(7L, "   ", admin, 3L);

        assertEquals("redirect:/admin/jobs/7",
                controller.forceCloseJob(7L, "   ", 3L, "detail", authentication, redirectAttributes));

        verify(redirectAttributes).addFlashAttribute("forceCloseErrorId", 7L);
        verify(redirectAttributes).addFlashAttribute("forceCloseReasonError", "Vui lòng nhập lý do gỡ tin.");
        verify(redirectAttributes, never()).addFlashAttribute(eq("error"), any());
    }

    @Test
    void forceCloseMapsStateAndVersionFailuresToGlobalError() {
        User admin = users.findByEmail("admin@test.local");
        doThrow(new BadRequestException("Chỉ có thể gỡ tin đang hiển thị công khai."))
                .when(jobs).forceClose(7L, "Vi phạm", admin, 3L);
        doThrow(new ConflictException("Tin tuyển dụng đã được thay đổi ở phiên khác."))
                .when(jobs).forceClose(8L, "Vi phạm", admin, 3L);

        controller.forceCloseJob(7L, "Vi phạm", 3L, null, authentication, redirectAttributes);
        controller.forceCloseJob(8L, "Vi phạm", 3L, null, authentication, redirectAttributes);

        verify(redirectAttributes).addFlashAttribute("error", "Chỉ có thể gỡ tin đang hiển thị công khai.");
        verify(redirectAttributes).addFlashAttribute("error", "Tin tuyển dụng đã được thay đổi ở phiên khác.");
        verify(redirectAttributes, never()).addFlashAttribute(eq("forceCloseReasonError"), any());
    }

    @Test
    void rejectMapsOnlyReasonValidationToFieldAndStateOrVersionToGlobalError() {
        User admin = users.findByEmail("admin@test.local");
        doThrow(new FieldValidationException("reason", "Vui lòng nhập lý do yêu cầu chỉnh sửa."))
                .when(jobs).reject(7L, "", admin, 3L);
        doThrow(new BadRequestException("Tin không còn chờ duyệt."))
                .when(jobs).reject(8L, "Lý do", admin, 3L);
        doThrow(new ConflictException("Phiên bản đã cũ."))
                .when(jobs).reject(9L, "Lý do", admin, 3L);

        assertEquals("redirect:/admin/jobs/7", controller.rejectJob(7L, "   ", 3L, "detail", authentication, redirectAttributes));
        controller.rejectJob(8L, "Lý do", 3L, null, authentication, redirectAttributes);
        controller.rejectJob(9L, "Lý do", 3L, null, authentication, redirectAttributes);

        verify(redirectAttributes).addFlashAttribute("rejectReasonError", "Vui lòng nhập lý do yêu cầu chỉnh sửa.");
        verify(redirectAttributes).addFlashAttribute("error", "Tin không còn chờ duyệt.");
        verify(redirectAttributes).addFlashAttribute("error", "Phiên bản đã cũ.");
    }
}
