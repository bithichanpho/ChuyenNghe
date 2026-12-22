package vn.chuyennghe.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import vn.chuyennghe.config.GlobalModelAdvice;
import vn.chuyennghe.dto.request.JobRequest;

public class JobTaxonomyValidator implements ConstraintValidator<ValidJobTaxonomy, JobRequest> {

    @Override
    public boolean isValid(JobRequest request, ConstraintValidatorContext context) {
        if (request == null) {
            return true;
        }
        boolean valid = true;
        context.disableDefaultConstraintViolation();
        if (request.getIndustry() != null && !request.getIndustry().isBlank()
                && !GlobalModelAdvice.INDUSTRIES.contains(request.getIndustry().trim())) {
            addViolation(context, "Ngành nghề không tồn tại trong danh mục", "industry");
            valid = false;
        }
        if (request.getLocation() != null && !request.getLocation().isBlank()
                && !GlobalModelAdvice.LOCATIONS.contains(request.getLocation().trim())) {
            addViolation(context, "Địa điểm không tồn tại trong danh mục", "location");
            valid = false;
        }
        return valid;
    }

    private void addViolation(ConstraintValidatorContext context, String message, String field) {
        context.buildConstraintViolationWithTemplate(message)
                .addPropertyNode(field)
                .addConstraintViolation();
    }
}
