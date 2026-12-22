package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CompanyCreateRequest {
    @NotBlank(message = "Vui lòng nhập tên công ty.")
    @Size(max = 150, message = "Tên công ty không được vượt quá 150 ký tự.")
    private String name;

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
}
