package vn.chuyennghe.model.entity;

/**
 * Vai trò người dùng trong hệ thống.
 * <p>Dùng cho phân quyền Spring Security: mỗi vai trò tương ứng một authority {@code ROLE_*}.
 */
public enum Role {

    CANDIDATE("Ứng viên"),
    EMPLOYER("Nhà tuyển dụng"),
    ADMIN("Quản trị viên");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
