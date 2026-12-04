package com.clinic.cms.common.error;

/** A domain rule was violated (e.g. double booking, insufficient stock). Maps to HTTP 409. */
public class BusinessRuleException extends RuntimeException {
    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() { return code; }
}
