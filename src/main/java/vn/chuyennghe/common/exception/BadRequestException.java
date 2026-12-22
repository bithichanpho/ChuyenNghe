package vn.chuyennghe.common.exception;

/**
 * Lỗi do dữ liệu đầu vào không hợp lệ (người dùng có thể tự sửa và thử lại).
 * <p>Kế thừa {@link IllegalArgumentException} để tương thích với các chỗ bắt lỗi hiện có
 * ở tầng controller.
 */
public class BadRequestException extends IllegalArgumentException {

    public BadRequestException(String message) {
        super(message);
    }
}
