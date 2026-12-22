package vn.chuyennghe.validation;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import vn.chuyennghe.dto.request.ChangePasswordRequest;
import vn.chuyennghe.dto.request.ProfileRequest;
import vn.chuyennghe.dto.request.RegisterRequest;
import vn.chuyennghe.dto.request.ResetPasswordRequest;

import static org.junit.jupiter.api.Assertions.*;

class ValidationPoliciesTest {
    @Test
    void phoneIsNormalizedBeforeVietnameseMobileValidation() {
        for (String input : new String[]{"0912345678", "0912 345 678", "0912-345-678", "+84912345678"}) {
            ProfileRequest form = new ProfileRequest();
            form.setPhone(input);
            assertTrue(ValidationPolicies.isValidOptionalPhone(form.getPhone()), input);
            assertEquals(0, Validation.buildDefaultValidatorFactory().getValidator().validate(form).size(), input);
        }
        assertFalse(ValidationPolicies.isValidOptionalPhone("0123456789"));
        assertFalse(ValidationPolicies.isValidOptionalPhone("0912abc678"));
    }

    @Test
    void registerForgotAndResendShareNormalizedEmailPolicy() {
        RegisterRequest form = new RegisterRequest();
        form.setEmail("  USER@Example.COM  ");
        assertEquals("user@example.com", form.getEmail());
        assertTrue(ValidationPolicies.isValidEmail(form.getEmail()));
        assertFalse(ValidationPolicies.isValidEmail("a@b.c"));
        assertFalse(ValidationPolicies.isValidEmail("not-an-email"));
    }

    @Test
    void currentAndConfirmationPasswordsRejectMoreThan72Characters() {
        var validator = Validation.buildDefaultValidatorFactory().getValidator();
        ChangePasswordRequest change = new ChangePasswordRequest();
        change.setCurrentPassword("x".repeat(73)); change.setPassword("password1"); change.setConfirmPassword("x".repeat(73));
        assertTrue(validator.validate(change).stream().anyMatch(v -> v.getPropertyPath().toString().equals("currentPassword")));
        assertTrue(validator.validate(change).stream().anyMatch(v -> v.getPropertyPath().toString().equals("confirmPassword")));

        ResetPasswordRequest reset = new ResetPasswordRequest();
        reset.setPassword("password1"); reset.setConfirmPassword("x".repeat(73));
        assertTrue(validator.validate(reset).stream().anyMatch(v -> v.getPropertyPath().toString().equals("confirmPassword")));

        RegisterRequest register = new RegisterRequest();
        register.setFullName("Test"); register.setEmail("test@example.com"); register.setPassword("password1"); register.setConfirmPassword("x".repeat(73));
        assertTrue(validator.validate(register).stream().anyMatch(v -> v.getPropertyPath().toString().equals("confirmPassword")));
    }
}
