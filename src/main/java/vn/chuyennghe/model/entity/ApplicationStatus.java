package vn.chuyennghe.model.entity;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Trạng thái xử lý một đơn ứng tuyển và máy trạng thái nghiệp vụ.
 *
 * <pre>
 * SUBMITTED ─▶ SCREENING ─▶ INTERVIEW ─▶ OFFER ─▶ ACCEPTED
 *     │            │             │          │
 *     └────────────┴─────────────┴──────────┴──▶ REJECTED
 *     └────────────┴─────────────┴──────────┴──▶ WITHDRAWN
 * </pre>
 * Không được nhảy cóc; ACCEPTED/REJECTED/WITHDRAWN là trạng thái cuối.
 */
public enum ApplicationStatus {

    SUBMITTED("Đã nộp", "badge--info"),
    SCREENING("Đang xem hồ sơ", "badge--warn"),
    INTERVIEW("Phỏng vấn", "badge--warn"),
    OFFER("Đề nghị làm việc", "badge--ok"),
    ACCEPTED("Đã nhận việc", "badge--ok"),
    REJECTED("Chưa phù hợp", "badge--danger"),
    WITHDRAWN("Đã rút đơn", "badge--neutral");

    private final String label;
    private final String cssClass;

    ApplicationStatus(String label, String cssClass) {
        this.label = label;
        this.cssClass = cssClass;
    }

    public String getLabel() {
        return label;
    }

    public String getCssClass() {
        return cssClass;
    }

    /** Các trạng thái được phép chuyển tới từ trạng thái hiện tại. */
    public Set<ApplicationStatus> allowedNext() {
        return switch (this) {
            case SUBMITTED -> EnumSet.of(SCREENING, REJECTED, WITHDRAWN);
            case SCREENING -> EnumSet.of(INTERVIEW, REJECTED, WITHDRAWN);
            case INTERVIEW -> EnumSet.of(OFFER, REJECTED, WITHDRAWN);
            case OFFER -> EnumSet.of(ACCEPTED, REJECTED, WITHDRAWN);
            case ACCEPTED, REJECTED, WITHDRAWN -> EnumSet.noneOf(ApplicationStatus.class);
        };
    }

    public boolean canTransitionTo(ApplicationStatus next) {
        return next != null && allowedNext().contains(next);
    }

    public boolean isTerminal() {
        return allowedNext().isEmpty();
    }

    /** Trạng thái chỉ do ứng viên thực hiện. */
    public boolean isCandidateOnly() {
        return this == ACCEPTED || this == WITHDRAWN;
    }

    /** Các trạng thái mà nhà tuyển dụng có thể chọn từ UI. */
    public List<ApplicationStatus> getEmployerTargets() {
        return allowedNext().stream().filter(s -> !s.isCandidateOnly()).toList();
    }
}
