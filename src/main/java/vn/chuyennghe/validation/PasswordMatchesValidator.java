package vn.chuyennghe.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.dto.request.ChangePasswordRequest;
import vn.chuyennghe.dto.request.ResetPasswordRequest;

/**
 * Bộ kiểm tra cho {@link PasswordMatches}.
 */
public class PasswordMatchesValidator implements ConstraintValidator<PasswordMatches, Object> {

    @Override
    public boolean isValid(Object value, ConstraintValidatorContext context) {
        String password = null;
        String confirm = null;
        if (value instanceof RegisterRequest request) { password = request.getPassword(); confirm = request.getConfirmPassword(); }
        else if (value instanceof ChangePasswordRequest request) { password = request.getPassword(); confirm = request.getConfirmPassword(); }
        else if (value instanceof ResetPasswordRequest request) { password = request.getPassword(); confirm = request.getConfirmPassword(); }
        else return true;

        if (password == null || confirm == null || password.isBlank() || confirm.isBlank()) return true;
        boolean valid = password.equals(confirm);
        if (!valid) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate("Mật khẩu nhập lại chưa khớp.")
                    .addPropertyNode("confirmPassword")
                    .addConstraintViolation();
        }
        return valid;
    }
}
