package vn.chuyennghe.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuthRateLimitServiceTest {
    private static final class MutableClock extends Clock {
        private Instant instant;
        private MutableClock(Instant instant) { this.instant = instant; }
        void advanceSeconds(long seconds) { instant = instant.plusSeconds(seconds); }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return instant; }
    }

    @Test
    void concurrentPasswordResetCooldownAllowsOnlyOneRequest() throws Exception {
        AuthRateLimitService service = new AuthRateLimitService(Clock.systemUTC());
        try (var executor = Executors.newFixedThreadPool(8)) {
            CountDownLatch ready = new CountDownLatch(8);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(() -> { ready.countDown(); start.await(); return service.allowPasswordReset("User@Example.com"); }));
            }
            ready.await();
            start.countDown();
            int allowed = 0;
            for (Future<Boolean> result : results) if (result.get()) allowed++;
            assertEquals(1, allowed);
        }
    }

    @Test
    void staleCooldownEntriesArePurged() {
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AuthRateLimitService service = new AuthRateLimitService(clock);
        for (int i = 0; i < 501; i++) service.allowPasswordReset("user" + i + "@example.com");
        clock.advanceSeconds(61);

        service.allowPasswordReset("fresh@example.com");

        assertEquals(1, service.trackedEntryCount());
    }
}
