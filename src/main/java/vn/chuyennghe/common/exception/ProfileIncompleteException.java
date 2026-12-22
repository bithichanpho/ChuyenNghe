package vn.chuyennghe.common.exception;

/** Hồ sơ ứng viên chưa đủ điều kiện tối thiểu để thực hiện một nghiệp vụ. */
public class ProfileIncompleteException extends BadRequestException {
    public ProfileIncompleteException(String message) {
        super(message);
    }
}
