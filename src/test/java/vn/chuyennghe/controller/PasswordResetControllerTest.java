package vn.chuyennghe.controller;

import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import vn.chuyennghe.service.PasswordResetService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class PasswordResetControllerTest {

    @Test
    void forgotPasswordAlwaysUsesGenericPublicSuccessMessage() {
        PasswordResetService service = mock(PasswordResetService.class);
        PasswordResetController controller = new PasswordResetController(service);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String result = controller.requestReset("person@example.com", new ExtendedModelMap(), redirect);

        assertEquals("redirect:/forgot-password", result);
        assertEquals("Nếu email hợp lệ, hướng dẫn tiếp theo đã được gửi đến email của bạn.",
                redirect.getFlashAttributes().get("success"));
        verify(service).requestReset("person@example.com");
    }
}
