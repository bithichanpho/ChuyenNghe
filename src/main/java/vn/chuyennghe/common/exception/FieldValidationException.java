package vn.chuyennghe.common.exception;

/** Lỗi dữ liệu đầu vào gắn trực tiếp với một field cụ thể của form. */
public class FieldValidationException extends BadRequestException {
    private final String field;

    public FieldValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
