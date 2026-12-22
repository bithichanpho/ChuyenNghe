package vn.chuyennghe.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import vn.chuyennghe.dto.request.JobRequest;

public class SalaryRangeValidator implements ConstraintValidator<ValidSalaryRange, JobRequest> {

    @Override
    public boolean isValid(JobRequest request, ConstraintValidatorContext context) {
        if (request == null || request.isNegotiable()) {
            return true;
        }
        Integer min = request.getSalaryMin();
        Integer max = request.getSalaryMax();
        if (min == null && max == null) {
            return violation(context, "Vui lòng nhập ít nhất một mức lương hoặc chọn Thương lượng", "salaryMin");
        }
        if (min != null && max != null && min > max) {
            return violation(context, "Lương tối thiểu không được lớn hơn lương tối đa", "salaryMax");
        }
        return true;
    }

    private boolean violation(ConstraintValidatorContext context, String message, String field) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message)
                .addPropertyNode(field)
                .addConstraintViolation();
        return false;
    }
}
