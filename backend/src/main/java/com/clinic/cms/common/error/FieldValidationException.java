package com.clinic.cms.common.error;

import com.clinic.cms.common.api.ApiError.FieldViolation;
import java.util.List;

/** Business-level input validation that names the offending fields (HTTP 400, same shape as bean validation). */
public class FieldValidationException extends RuntimeException {

    private final transient List<FieldViolation> violations;

    public FieldValidationException(List<FieldViolation> violations) {
        super("Request validation failed");
        this.violations = List.copyOf(violations);
    }

    public List<FieldViolation> getViolations() {
        return violations;
    }
}
