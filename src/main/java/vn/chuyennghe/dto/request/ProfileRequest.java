package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import vn.chuyennghe.validation.ValidationPolicies;

/**
 * Dữ liệu form hồ sơ / CV ứng viên.
 */
@Getter
@Setter
public class ProfileRequest {

    @Size(max = 150, message = "Chức danh quá dài")
    private String title;

    @Size(max = 30, message = "Số điện thoại quá dài")
    @Pattern(regexp = "^$|" + ValidationPolicies.PHONE_PATTERN, message = "Số điện thoại chưa đúng định dạng.")
    private String phone;

    public void setPhone(String phone) {
        this.phone = ValidationPolicies.normalizePhone(phone);
    }

    @Size(max = 2000, message = "Phần giới thiệu quá dài")
    private String summary;

    @Size(max = 4000, message = "Phần kinh nghiệm quá dài")
    private String experience;

    @Min(value = 0, message = "Số năm kinh nghiệm không được âm")
    @Max(value = 60, message = "Số năm kinh nghiệm không hợp lý")
    private Integer experienceYears;

    @Size(max = 2000, message = "Phần học vấn quá dài")
    private String education;

    @Size(max = 500, message = "Danh sách kỹ năng quá dài")
    private String skills;
}
