package vn.chuyennghe.model.entity;

public enum CompanyMembershipStatus {
    NONE("Chưa tham gia"),
    OWNER("Chủ công ty"),
    PENDING("Chờ chủ công ty duyệt"),
    ACTIVE("Thành viên đang hoạt động"),
    REJECTED("Đã từ chối");

    private final String label;

    CompanyMembershipStatus(String label) { this.label = label; }
    public String getLabel() { return label; }
}
