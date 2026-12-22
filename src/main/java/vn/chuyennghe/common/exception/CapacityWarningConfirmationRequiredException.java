package vn.chuyennghe.common.exception;

/**
 * Cảnh báo nghiệp vụ: việc gửi offer mới sẽ làm tổng số offer chờ phản hồi
 * vượt số vị trí còn lại. Hệ thống cho phép recruiter tiếp tục nhưng phải
 * xác nhận rõ ràng trên UI.
 */
public class CapacityWarningConfirmationRequiredException extends BadRequestException {
    public CapacityWarningConfirmationRequiredException(String message) {
        super(message);
    }
}
