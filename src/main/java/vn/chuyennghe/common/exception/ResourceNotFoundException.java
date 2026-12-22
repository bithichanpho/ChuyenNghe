package vn.chuyennghe.common.exception;

/**
 * Không tìm thấy dữ liệu được yêu cầu (tin tuyển dụng, tài khoản, đơn ứng tuyển...).
 */
public class ResourceNotFoundException extends IllegalArgumentException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
