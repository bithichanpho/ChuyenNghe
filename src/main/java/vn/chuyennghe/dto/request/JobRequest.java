package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;
import vn.chuyennghe.model.entity.EmploymentType;
import vn.chuyennghe.model.entity.JobLevel;
import vn.chuyennghe.validation.ValidSalaryRange;
import vn.chuyennghe.validation.ValidJobTaxonomy;

import java.time.LocalDate;

/**
 * Dữ liệu form đăng / sửa tin tuyển dụng.
 */
@Getter
@Setter
@ValidSalaryRange
@ValidJobTaxonomy
public class JobRequest {

    /** Có giá trị khi SỬA tin đã tồn tại; null khi đăng tin mới. */
    private Long id;

    /** Version lúc mở form, dùng để chống ghi đè thay đổi của phiên khác. */
    private Long version;

    @NotBlank(message = "Vui lòng nhập tiêu đề tin tuyển dụng")
    @Size(max = 200, message = "Tiêu đề quá dài (tối đa 200 ký tự)")
    private String title;

    @NotBlank(message = "Vui lòng chọn ngành nghề")
    @Size(max = 120, message = "Ngành nghề không được vượt quá 120 ký tự")
    private String industry;

    @NotBlank(message = "Vui lòng chọn địa điểm")
    @Size(max = 120, message = "Địa điểm không được vượt quá 120 ký tự")
    private String location;

    @NotNull(message = "Vui lòng chọn loại hình làm việc")
    private EmploymentType employmentType = EmploymentType.FULL_TIME;

    @NotNull(message = "Vui lòng chọn cấp bậc")
    private JobLevel level = JobLevel.STAFF;

    /** Lương tối thiểu / tối đa — đơn vị: triệu VNĐ. Để trống = thương lượng. */
    @Min(value = 1, message = "Lương phải lớn hơn 0")
    @Max(value = 1000, message = "Lương không hợp lệ")
    private Integer salaryMin;

    @Min(value = 1, message = "Lương phải lớn hơn 0")
    @Max(value = 1000, message = "Lương không hợp lệ")
    private Integer salaryMax;

    /** Tick chọn nếu muốn ghi "Thương lượng" thay cho khoảng lương. */
    private boolean negotiable;

    @Size(max = 300, message = "Danh sách từ khoá quá dài")
    private String tags;

    @NotBlank(message = "Vui lòng nhập mô tả công việc")
    @Size(max = 4000, message = "Mô tả quá dài")
    private String description;

    @NotBlank(message = "Vui lòng nhập yêu cầu ứng viên")
    @Size(max = 4000, message = "Yêu cầu quá dài")
    private String requirements;

    @Size(max = 3000, message = "Quyền lợi quá dài")
    private String benefits;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @NotNull(message = "Vui lòng chọn hạn nhận hồ sơ")
    @FutureOrPresent(message = "Hạn nhận hồ sơ không được nằm trong quá khứ")
    private LocalDate deadline;

    @NotNull(message = "Vui lòng nhập số lượng cần tuyển")
    @Min(value = 1, message = "Số lượng tuyển phải ít nhất 1 người")
    @Max(value = 1000, message = "Số lượng tuyển không được vượt quá 1000 người")
    private Integer quantity = 1;

    /** Chuỗi lương hiển thị ở thẻ xem trước trong form. */
    public String getSalaryPreview() {
        if (negotiable || (salaryMin == null && salaryMax == null)) {
            return "Thương lượng";
        }
        if (salaryMin != null && salaryMax != null) {
            return salaryMin + " – " + salaryMax + " triệu";
        }
        if (salaryMin != null) {
            return "Từ " + salaryMin + " triệu";
        }
        return "Đến " + salaryMax + " triệu";
    }
}
