package vn.chuyennghe.model.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Vòng đời của một tin tuyển dụng và các chuyển trạng thái hợp lệ.
 *
 * <pre>
 * PENDING_APPROVAL ─▶ ACTIVE ─▶ EXPIRED
 *        │        ╲      │
 *        ├─────────▶ EXPIRED
 *        └──────────────▶ REJECTED / CLOSED
 * REJECTED / EXPIRED / CLOSED ─▶ PENDING_APPROVAL (khi gửi duyệt lại)
 * </pre>
 */
public enum JobStatus {

    PENDING_APPROVAL("Chờ duyệt", "badge--warn"),
    ACTIVE("Đang hiển thị", "badge--ok"),
    REJECTED("Bị từ chối", "badge--danger"),
    EXPIRED("Hết hạn", "badge--danger"),
    CLOSED("Đã đóng", "badge--neutral");

    private final String label;
    private final String cssClass;

    JobStatus(String label, String cssClass) {
        this.label = label;
        this.cssClass = cssClass;
    }

    public String getLabel() {
        return label;
    }

    public String getCssClass() {
        return cssClass;
    }

    public Set<JobStatus> allowedNext() {
        return switch (this) {
            case PENDING_APPROVAL -> EnumSet.of(ACTIVE, REJECTED, EXPIRED, CLOSED);
            case ACTIVE -> EnumSet.of(PENDING_APPROVAL, EXPIRED, CLOSED);
            case REJECTED, EXPIRED -> EnumSet.of(PENDING_APPROVAL, CLOSED);
            case CLOSED -> EnumSet.of(PENDING_APPROVAL);
        };
    }

    public boolean canTransitionTo(JobStatus next) {
        return next != null && allowedNext().contains(next);
    }

    /** Tin đang mở cho ứng viên / hoặc còn có thể đóng chủ động. */
    public boolean isOpen() {
        return this == PENDING_APPROVAL || this == ACTIVE;
    }
}
