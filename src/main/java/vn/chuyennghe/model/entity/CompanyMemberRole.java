package vn.chuyennghe.model.entity;

/**
 * Quyền nghiệp vụ của một nhân sự tuyển dụng trong công ty.
 * <p>Không thay thế CompanyMembershipStatus: status mô tả trạng thái tham gia,
 * còn role mô tả phạm vi quyền sau khi đã được phê duyệt.</p>
 */
public enum CompanyMemberRole {
    OWNER("Chủ công ty"),
    RECRUITER("Recruiter"),
    INTERVIEWER("Interviewer");

    private final String label;

    CompanyMemberRole(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
