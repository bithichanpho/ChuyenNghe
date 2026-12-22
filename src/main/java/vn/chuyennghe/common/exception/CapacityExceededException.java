package vn.chuyennghe.common.exception;

/**
 * Lỗi nghiệp vụ đặc biệt: headcount đã đủ nhưng các thay đổi đóng hồ sơ phải
 * được commit trước khi trả thông báo cho người dùng.
 */
public class CapacityExceededException extends BadRequestException {
    public CapacityExceededException(String message) {
        super(message);
    }
}
