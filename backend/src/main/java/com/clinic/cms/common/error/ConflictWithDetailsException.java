package com.clinic.cms.common.error;

/** A 409 whose response includes structured details, so the client can show the user what conflicts. */
public class ConflictWithDetailsException extends RuntimeException {

    private final String code;
    private final transient Object details;

    public ConflictWithDetailsException(String code, String message, Object details) {
        super(message);
        this.code = code;
        this.details = details;
    }

    public String getCode() {
        return code;
    }

    public Object getDetails() {
        return details;
    }
}
