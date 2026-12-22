package vn.chuyennghe.model.entity;

public enum OfferStatus {
    PENDING("Đang chờ ứng viên", "badge--warn"),
    ACCEPTED("Ứng viên đã nhận", "badge--ok"),
    DECLINED("Ứng viên đã từ chối", "badge--danger"),
    CANCELLED("Đã huỷ", "badge--neutral"),
    EXPIRED("Đã hết hạn", "badge--danger");

    private final String label;
    private final String cssClass;

    OfferStatus(String label, String cssClass) {
        this.label = label;
        this.cssClass = cssClass;
    }

    public String getLabel() { return label; }
    public String getCssClass() { return cssClass; }
}
