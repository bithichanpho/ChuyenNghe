package vn.chuyennghe.model.entity;

/**
 * Nguồn hồ sơ dùng cho một đơn ứng tuyển.
 */
public enum ApplicationSubmissionType {
    WEB_PROFILE("Hồ sơ trên website"),
    UPLOADED_CV("CV PDF tải từ máy");

    private final String label;

    ApplicationSubmissionType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
