package vn.chuyennghe.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AccountProfileRequest {
    @NotBlank(message = "Vui lòng nhập họ và tên.")
    @Size(max = 120, message = "Họ tên không được vượt quá 120 ký tự.")
    private String fullName;
}
