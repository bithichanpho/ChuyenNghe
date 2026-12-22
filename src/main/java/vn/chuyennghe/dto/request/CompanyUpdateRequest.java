package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import vn.chuyennghe.validation.ValidationPolicies;

@Getter
@Setter
public class CompanyUpdateRequest {
    @NotNull(message = "Thiếu phiên bản hồ sơ công ty. Vui lòng tải lại trang.")
    private Long expectedVersion;
    @Size(max = 120, message = "Ngành không được vượt quá 120 ký tự.")
    private String sector;
    @Size(max = 50, message = "Quy mô không được vượt quá 50 ký tự.")
    private String sizeLabel;
    @Size(max = 120, message = "Địa điểm không được vượt quá 120 ký tự.")
    private String location;
    @Size(max = 4, message = "Năm thành lập không hợp lệ.")
    @Pattern(regexp = "^$|\\d{4}", message = "Năm thành lập phải gồm 4 chữ số.")
    private String foundedYear;
    @Size(max = 4000, message = "Giới thiệu không được vượt quá 4000 ký tự.")
    private String about;
    @Size(max = 1000, message = "Giá trị văn hoá không được vượt quá 1000 ký tự.")
    private String valuesText;
    @Size(max = 120, message = "Tên ảnh 1 không được vượt quá 120 ký tự.")
    @Pattern(regexp = ValidationPolicies.OPTIONAL_SAFE_IMAGE_FILENAME_PATTERN, message = "Tên ảnh 1 phải là filename ảnh jpg, jpeg, png hoặc webp hợp lệ.")
    private String gallery1;
    @Size(max = 120, message = "Tên ảnh 2 không được vượt quá 120 ký tự.")
    @Pattern(regexp = ValidationPolicies.OPTIONAL_SAFE_IMAGE_FILENAME_PATTERN, message = "Tên ảnh 2 phải là filename ảnh jpg, jpeg, png hoặc webp hợp lệ.")
    private String gallery2;

    public void setGallery1(String gallery1) { this.gallery1 = gallery1 == null ? null : gallery1.trim(); }
    public void setGallery2(String gallery2) { this.gallery2 = gallery2 == null ? null : gallery2.trim(); }
}
