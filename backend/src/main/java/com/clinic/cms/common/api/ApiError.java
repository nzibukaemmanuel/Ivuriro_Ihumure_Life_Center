package com.clinic.cms.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Consistent error envelope returned by every failing endpoint. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(Instant timestamp, int status, String code, String message,
                       String path, List<FieldViolation> violations) {

    public record FieldViolation(String field, String message) {}
}
