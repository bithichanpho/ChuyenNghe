package vn.chuyennghe.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Kiểm tra "mật khẩu" và "nhập lại mật khẩu" trùng khớp — đặt trên cả lớp form đăng ký.
 */
@Documented
@Constraint(validatedBy = PasswordMatchesValidator.class)
@Target({ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PasswordMatches {

    String message() default "Mật khẩu nhập lại chưa khớp";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
