package vn.chuyennghe.model.entity;

/**
 * Loại hình làm việc.
 */
public enum EmploymentType {

    FULL_TIME("Toàn thời gian"),
    PART_TIME("Bán thời gian"),
    INTERNSHIP("Thực tập"),
    REMOTE("Remote"),
    HYBRID("Hybrid");

    private final String label;

    EmploymentType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
