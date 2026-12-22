package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import vn.chuyennghe.model.entity.EvaluationRecommendation;

@Getter @Setter
public class CandidateEvaluationRequest {
    @NotNull(message = "Vui lòng chọn vòng phỏng vấn.")
    private Long interviewId;

    @NotNull(message = "Vui lòng nhập điểm Kỹ năng.")
    @DecimalMin(value = "0.00", inclusive = true, message = "Điểm Kỹ năng không được nhỏ hơn 0.")
    @DecimalMax(value = "10.00", inclusive = true, message = "Điểm Kỹ năng không được lớn hơn 10.")
    @Digits(integer = 2, fraction = 2, message = "Điểm Kỹ năng chỉ được có tối đa 2 chữ số thập phân.")
    private BigDecimal skillScore;

    @NotNull(message = "Vui lòng nhập điểm Kinh nghiệm.")
    @DecimalMin(value = "0.00", inclusive = true, message = "Điểm Kinh nghiệm không được nhỏ hơn 0.")
    @DecimalMax(value = "10.00", inclusive = true, message = "Điểm Kinh nghiệm không được lớn hơn 10.")
    @Digits(integer = 2, fraction = 2, message = "Điểm Kinh nghiệm chỉ được có tối đa 2 chữ số thập phân.")
    private BigDecimal experienceScore;

    @NotNull(message = "Vui lòng nhập điểm Kỹ thuật.")
    @DecimalMin(value = "0.00", inclusive = true, message = "Điểm Kỹ thuật không được nhỏ hơn 0.")
    @DecimalMax(value = "10.00", inclusive = true, message = "Điểm Kỹ thuật không được lớn hơn 10.")
    @Digits(integer = 2, fraction = 2, message = "Điểm Kỹ thuật chỉ được có tối đa 2 chữ số thập phân.")
    private BigDecimal technicalScore;

    @NotNull(message = "Vui lòng nhập điểm Phỏng vấn.")
    @DecimalMin(value = "0.00", inclusive = true, message = "Điểm Phỏng vấn không được nhỏ hơn 0.")
    @DecimalMax(value = "10.00", inclusive = true, message = "Điểm Phỏng vấn không được lớn hơn 10.")
    @Digits(integer = 2, fraction = 2, message = "Điểm Phỏng vấn chỉ được có tối đa 2 chữ số thập phân.")
    private BigDecimal interviewScore;

    @NotNull(message = "Vui lòng nhập điểm Culture fit.")
    @DecimalMin(value = "0.00", inclusive = true, message = "Điểm Culture fit không được nhỏ hơn 0.")
    @DecimalMax(value = "10.00", inclusive = true, message = "Điểm Culture fit không được lớn hơn 10.")
    @Digits(integer = 2, fraction = 2, message = "Điểm Culture fit chỉ được có tối đa 2 chữ số thập phân.")
    private BigDecimal cultureFitScore;
    @NotNull(message = "Vui lòng chọn đề xuất tuyển dụng.")
    private EvaluationRecommendation recommendation;

    /** Phiên bản scorecard khi form được mở; dùng để chống ghi đè stale update. */
    private Long version;

    @Size(max = 2000, message = "Nhận xét không được vượt quá 2000 ký tự.")
    private String comments;
}
