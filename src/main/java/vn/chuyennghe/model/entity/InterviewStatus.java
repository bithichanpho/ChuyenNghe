package vn.chuyennghe.model.entity;

public enum InterviewStatus {
    SCHEDULED("Đã lên lịch", "badge--warn"),
    CONFIRMED("Ứng viên đã xác nhận", "badge--ok"),
    DECLINED("Ứng viên đã từ chối", "badge--danger"),
    COMPLETED("Đã hoàn thành", "badge--ok"),
    CANCELLED("Đã huỷ", "badge--neutral"),
    NO_SHOW("Không tham dự", "badge--danger");

    private final String label;
    private final String cssClass;

    InterviewStatus(String label, String cssClass) { this.label = label; this.cssClass = cssClass; }
    public String getLabel() { return label; }
    public String getCssClass() { return cssClass; }
}
