package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import vn.chuyennghe.validation.PasswordMatches;

@Getter
@Setter
@PasswordMatches
public class ChangePasswordRequest {
    @NotBlank(message = "Vui lòng nhập mật khẩu hiện tại.")
    @Size(max = 72, message = "Mật khẩu hiện tại không được vượt quá 72 ký tự.")
    private String currentPassword;

    @NotBlank(message = "Vui lòng nhập mật khẩu mới.")
    @Size(min = 8, max = 72, message = "Mật khẩu mới cần từ 8 đến 72 ký tự.")
    private String password;

    @NotBlank(message = "Vui lòng nhập lại mật khẩu mới.")
    @Size(max = 72, message = "Mật khẩu nhập lại không được vượt quá 72 ký tự.")
    private String confirmPassword;
}
