package vn.chuyennghe.validation;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Các policy validation dùng chung giữa form và tầng nghiệp vụ. */
public final class ValidationPolicies {
    public static final int EMAIL_MAX_LENGTH = 150;
    public static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$";
    public static final String PHONE_PATTERN = "^(\\+84|0)(3|5|7|8|9)\\d{8}$";
    public static final String OPTIONAL_SAFE_IMAGE_FILENAME_PATTERN =
            "^$|(?!.*\\.\\.)[A-Za-z0-9][A-Za-z0-9._-]*\\.(?i:jpg|jpeg|png|webp)$";

    private static final Pattern EMAIL = Pattern.compile(EMAIL_PATTERN);
    private static final Pattern PHONE = Pattern.compile(PHONE_PATTERN);
    private static final Pattern SAFE_IMAGE_FILENAME = Pattern.compile(OPTIONAL_SAFE_IMAGE_FILENAME_PATTERN);

    private ValidationPolicies() {}

    public static String normalizeEmail(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String value) {
        String normalized = normalizeEmail(value);
        return !normalized.isBlank()
                && normalized.length() <= EMAIL_MAX_LENGTH
                && EMAIL.matcher(normalized).matches();
    }

    public static String normalizePhone(String value) {
        return value == null ? null : value.trim().replaceAll("[\\s.-]", "");
    }

    public static boolean isValidOptionalPhone(String value) {
        String normalized = normalizePhone(value);
        return normalized == null || normalized.isBlank() || PHONE.matcher(normalized).matches();
    }

    public static boolean isValidOptionalImageFilename(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.length() <= 120 && SAFE_IMAGE_FILENAME.matcher(normalized).matches();
    }

    public static boolean isValidMeetingUrl(String value) {
        return isValidMeetingUrl(value, null);
    }

    public static boolean isValidMeetingUrl(String value, String meetingType) {
        if (value == null || value.isBlank()) return false;
        try {
            URI uri = URI.create(value.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) return false;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getPath() == null ? "" : uri.getPath();
            boolean googleMeet = "meet.google.com".equals(host)
                    && path.matches("/[A-Za-z0-9-]{3,50}/?");
            boolean zoomHost = "zoom.us".equals(host) || host.endsWith(".zoom.us");
            boolean zoom = zoomHost
                    && (path.matches("/j/\\d{8,14}/?") || path.matches("/my/[A-Za-z0-9._-]+/?"));
            if ("GOOGLE_MEET".equals(meetingType)) return googleMeet;
            if ("ZOOM".equals(meetingType)) return zoom;
            return meetingType == null && (googleMeet || zoom);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
