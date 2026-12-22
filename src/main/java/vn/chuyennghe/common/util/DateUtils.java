package vn.chuyennghe.common.util;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Các hàm định dạng ngày tháng dùng chung cho giao diện (Thymeleaf gọi qua getter của entity).
 */
public final class DateUtils {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DM_HM = DateTimeFormatter.ofPattern("dd/MM · HH:mm");

    private DateUtils() {
        // lớp tiện ích — không khởi tạo
    }

    /** "29/09/2026" */
    public static String formatDate(LocalDate date) {
        return date == null ? "" : date.format(DMY);
    }

    /** "29/09/2026" từ giá trị ngày-giờ. */
    public static String formatDate(LocalDateTime dateTime) {
        return dateTime == null ? "" : dateTime.format(DMY);
    }

    /** "29/09 · 16:20" */
    public static String formatDateTimeShort(LocalDateTime dateTime) {
        return dateTime == null ? "" : dateTime.format(DM_HM);
    }

    /** "Mới đăng" | "3 ngày trước" — dùng cho thẻ tin tuyển dụng. */
    public static String timeAgo(LocalDateTime time) {
        if (time == null) {
            return "";
        }
        long days = ChronoUnit.DAYS.between(time.toLocalDate(), LocalDate.now());
        return days <= 0 ? "Mới đăng" : days + " ngày trước";
    }
}
