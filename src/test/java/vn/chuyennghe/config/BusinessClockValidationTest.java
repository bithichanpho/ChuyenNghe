package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.dto.request.JobRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BusinessClockValidationTest {

    private final Clock boundaryClock = Clock.fixed(
            Instant.parse("2026-10-04T17:30:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    @Test
    void futureOrPresentUsesBusinessDateAcrossUtcBoundary() {
        var validator = new TimeConfig().defaultValidator(boundaryClock);
        validator.afterPropertiesSet();
        JobRequest request = new JobRequest();
        // UTC vẫn là 04/10, nhưng giờ nghiệp vụ Asia/Ho_Chi_Minh đã sang 05/10.
        request.setDeadline(LocalDate.of(2026, 10, 4));

        assertTrue(validator.validate(request).stream()
                .anyMatch(v -> v.getPropertyPath().toString().equals("deadline")));
        validator.close();
    }

    @Test
    void quantityIsRequiredOnServer() {
        var validator = new TimeConfig().defaultValidator(boundaryClock);
        validator.afterPropertiesSet();
        JobRequest request = new JobRequest();
        request.setDeadline(LocalDate.of(2026, 10, 6));
        request.setQuantity(null);

        assertTrue(validator.validate(request).stream()
                .anyMatch(v -> v.getPropertyPath().toString().equals("quantity")));
        validator.close();
    }
}
