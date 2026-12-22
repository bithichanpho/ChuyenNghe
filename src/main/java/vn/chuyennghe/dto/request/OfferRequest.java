package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

/** Dữ liệu form đề nghị làm việc. Nhận ngày/giờ dưới dạng String để tránh 400 trước khi controller chạy. */
@Getter
@Setter
public class OfferRequest {
    @NotBlank(message = "Vui lòng nhập mức lương.")
    @Pattern(regexp = "\\d+", message = "Mức lương phải là số nguyên dương.")
    private String salary;

    @NotBlank(message = "Vui lòng chọn ngày bắt đầu.")
    @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "Ngày bắt đầu không đúng định dạng.")
    private String startDate;

    @NotBlank(message = "Vui lòng chọn thời hạn offer.")
    @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}", message = "Thời hạn offer không đúng định dạng.")
    private String expiresAt;

    @Size(max = 1200, message = "Phúc lợi không được vượt quá 1200 ký tự.")
    private String benefits;

    @Size(max = 80, message = "Loại hợp đồng không được vượt quá 80 ký tự.")
    private String contractType;

    @Size(max = 2000, message = "Ghi chú không được vượt quá 2000 ký tự.")
    private String note;

    /** Recruiter đã chủ động xác nhận warning khi gửi offer vượt số slot còn lại. */
    private boolean confirmCapacityWarning;
}
