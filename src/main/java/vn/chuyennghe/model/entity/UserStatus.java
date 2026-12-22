package vn.chuyennghe.model.entity;

/**
 * Trạng thái tài khoản người dùng.
 */
public enum UserStatus {

    ACTIVE("Hoạt động", "badge--ok"),
    PENDING_VERIFICATION("Chờ xác minh", "badge--warn"),
    LOCKED("Tạm khoá", "badge--danger");

    private final String label;
    private final String cssClass;

    UserStatus(String label, String cssClass) {
        this.label = label;
        this.cssClass = cssClass;
    }

    public String getLabel() {
        return label;
    }

    public String getCssClass() {
        return cssClass;
    }
}
