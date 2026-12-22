package vn.chuyennghe.model.entity;

/** Đề xuất tuyển dụng của người đánh giá cho một vòng phỏng vấn. */
public enum EvaluationRecommendation {
    HIRE("Hire"),
    NO_HIRE("No hire");

    private final String label;
    EvaluationRecommendation(String label) { this.label = label; }
    public String getLabel() { return label; }
}
