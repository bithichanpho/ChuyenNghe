package vn.chuyennghe.model.entity;

/**
 * Cấp bậc công việc.
 */
public enum JobLevel {

    INTERN("Thực tập sinh"),
    FRESHER("Mới tốt nghiệp"),
    STAFF("Nhân viên"),
    SPECIALIST("Chuyên viên"),
    LEAD("Trưởng nhóm");

    private final String label;

    JobLevel(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
