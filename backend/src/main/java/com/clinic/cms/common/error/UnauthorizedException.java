package com.clinic.cms.common.error;

/** The caller could not be authenticated (bad credentials, invalid refresh token). Maps to HTTP 401. */
public class UnauthorizedException extends RuntimeException {
    private final String code;

    public UnauthorizedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() { return code; }
}
