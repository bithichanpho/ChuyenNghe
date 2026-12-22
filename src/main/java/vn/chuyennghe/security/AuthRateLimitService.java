package vn.chuyennghe.security;

import org.springframework.stereotype.Service;
import vn.chuyennghe.validation.ValidationPolicies;

import java.time.Duration;
import java.time.Instant;
import java.time.Clock;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.ConcurrentHashMap;

/** Rate limit nhẹ trong bộ nhớ cho môi trường local/demo; production nên thay bằng Redis. */
@Service
public class AuthRateLimitService {
    private record Counter(int attempts, Instant windowStart) {}
    private final Map<String, Counter> loginFailures = new ConcurrentHashMap<>();
    private final Map<String, Instant> resendNextAllowed = new ConcurrentHashMap<>();
    private final Map<String, Instant> passwordResetNextAllowed = new ConcurrentHashMap<>();

    private static final int PURGE_THRESHOLD = 500;
    private static final int MAX_ENTRIES_PER_BUCKET = 10_000;

    private final Clock clock;

    public AuthRateLimitService(Clock clock) {
        this.clock = clock;
    }

    /**
     * Khoá giới hạn = email + IP nguồn. Nhờ vậy kẻ tấn công nhập sai từ IP của họ không khoá được
     * tài khoản của nạn nhân khi nạn nhân đăng nhập từ IP khác. (Sau reverse proxy cần bật
     * server.forward-headers-strategy để getRemoteAddr trả về IP thật.)
     */
    public static String loginKey(String username, HttpServletRequest request) {
        String user = username == null ? "unknown" : ValidationPolicies.normalizeEmail(username);
        String ip = request == null || request.getRemoteAddr() == null ? "?" : request.getRemoteAddr();
        return user + "|" + ip;
    }

    private void purgeExpired() {
        Instant now = clock.instant();
        if (loginFailures.size() > PURGE_THRESHOLD) {
            loginFailures.entrySet().removeIf(e -> Duration.between(e.getValue().windowStart(), now).toMinutes() >= 10);
        }
        if (resendNextAllowed.size() > PURGE_THRESHOLD) resendNextAllowed.values().removeIf(t -> t.isBefore(now));
        if (passwordResetNextAllowed.size() > PURGE_THRESHOLD) passwordResetNextAllowed.values().removeIf(t -> t.isBefore(now));
        trimOldest(loginFailures);
        trimOldest(resendNextAllowed);
        trimOldest(passwordResetNextAllowed);
    }

    private static <V> void trimOldest(Map<String, V> entries) {
        int excess = entries.size() - MAX_ENTRIES_PER_BUCKET;
        if (excess <= 0) return;
        entries.keySet().stream().limit(excess).toList().forEach(entries::remove);
    }

    int trackedEntryCount() {
        return loginFailures.size() + resendNextAllowed.size() + passwordResetNextAllowed.size();
    }

    public boolean allowLoginFailure(String key) {
        purgeExpired();
        String normalized = key == null ? "unknown" : key.trim().toLowerCase();
        Instant now = clock.instant();
        java.util.concurrent.atomic.AtomicBoolean allowed = new java.util.concurrent.atomic.AtomicBoolean();
        loginFailures.compute(normalized, (ignored, current) -> {
            Counter next = current == null || Duration.between(current.windowStart(), now).toMinutes() >= 10
                    ? new Counter(1, now) : new Counter(current.attempts() + 1, current.windowStart());
            allowed.set(next.attempts() <= 5);
            return next;
        });
        return allowed.get();
    }

    public boolean tooManyLoginFailures(String key) {
        String normalized = key == null ? "unknown" : key.trim().toLowerCase();
        Counter current = loginFailures.get(normalized);
        if (current == null) return false;
        if (Duration.between(current.windowStart(), clock.instant()).toMinutes() >= 10) {
            loginFailures.remove(normalized, current);
            return false;
        }
        return current.attempts() >= 5;
    }

    public void clearLoginFailures(String key) {
        if (key != null) loginFailures.remove(key.trim().toLowerCase());
    }

    public boolean allowPasswordReset(String email) {
        purgeExpired();
        String normalized = email == null ? "" : email.trim().toLowerCase();
        return claimCooldown(passwordResetNextAllowed, normalized);
    }

    public boolean allowVerificationResend(String email) {
        purgeExpired();
        String normalized = email == null ? "" : email.trim().toLowerCase();
        return claimCooldown(resendNextAllowed, normalized);
    }

    private boolean claimCooldown(Map<String, Instant> limits, String key) {
        Instant now = clock.instant();
        java.util.concurrent.atomic.AtomicBoolean allowed = new java.util.concurrent.atomic.AtomicBoolean();
        limits.compute(key, (ignored, next) -> {
            if (next == null || !next.isAfter(now)) {
                allowed.set(true);
                return now.plusSeconds(60);
            }
            return next;
        });
        return allowed.get();
    }
}
