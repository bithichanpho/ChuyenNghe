package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.validation.PasswordMatches;
import vn.chuyennghe.validation.ValidationPolicies;

/**
 * Dữ liệu form đăng ký tài khoản.
 */
@Getter
@Setter
@PasswordMatches
public class RegisterRequest {

    @NotBlank(message = "Vui lòng nhập họ và tên")
    @Size(max = 120, message = "Họ tên quá dài")
    private String fullName;

    @NotBlank(message = "Vui lòng nhập email")
    @Pattern(regexp = ValidationPolicies.EMAIL_PATTERN, message = "Email chưa đúng định dạng (ví dụ: ten@example.com)")
    @Size(max = 150, message = "Email không được vượt quá 150 ký tự")
    private String email;

    public void setEmail(String email) {
        this.email = ValidationPolicies.normalizeEmail(email);
    }

    @NotBlank(message = "Vui lòng nhập mật khẩu")
    @Size(min = 8, max = 72, message = "Mật khẩu cần từ 8 đến 72 ký tự")
    private String password;

    @NotBlank(message = "Vui lòng nhập lại mật khẩu")
    @Size(max = 72, message = "Mật khẩu nhập lại không được vượt quá 72 ký tự")
    private String confirmPassword;

    /** CANDIDATE hoặc EMPLOYER (không cho tự đăng ký ADMIN). */
    private Role role = Role.CANDIDATE;

    /** Chỉ dùng khi role = EMPLOYER. */
    @Size(max = 150)
    private String companyName;

    @Size(max = 120)
    private String companySector;

    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }
}
