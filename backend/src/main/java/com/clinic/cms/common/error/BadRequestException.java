package com.clinic.cms.common.error;

/** The request itself is unacceptable (e.g. unsupported sort field). Maps to HTTP 400. */
public class BadRequestException extends RuntimeException {
    private final String code;

    public BadRequestException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() { return code; }
}
