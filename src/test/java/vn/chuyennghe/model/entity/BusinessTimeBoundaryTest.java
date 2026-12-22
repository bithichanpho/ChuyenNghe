package vn.chuyennghe.model.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class BusinessTimeBoundaryTest {
    @Test
    void jobDeadlineTodayIsOpenAndYesterdayIsPassed() {
        LocalDate today = LocalDate.of(2026, 10, 2);
        Job job = new Job();
        job.setDeadline(today);
        assertFalse(job.isDeadlinePassedAt(today));
        job.setDeadline(today.minusDays(1));
        assertTrue(job.isDeadlinePassedAt(today));
    }

    @Test
    void pendingOfferExpiresAtExactBoundary() {
        LocalDateTime now = LocalDateTime.of(2026, 10, 2, 10, 0);
        Offer offer = new Offer();
        offer.setStatus(OfferStatus.PENDING);
        offer.setExpiresAt(now);
        assertTrue(offer.isExpiredAt(now));
        assertFalse(offer.isExpiredAt(now.minusNanos(1)));
    }
}
