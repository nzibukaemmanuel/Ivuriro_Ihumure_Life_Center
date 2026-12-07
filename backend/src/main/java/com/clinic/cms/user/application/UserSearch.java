package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.UserStatus;
import java.time.LocalDate;

/**
 * Optional filters; null or blank means "no filter". {@code text} matches email or full name.
 * {@code createdFrom} and {@code createdTo} are inclusive days (clinic time) the account was created.
 */
public record UserSearch(String text, UserStatus status, String roleCode, LocalDate createdFrom, LocalDate createdTo) {

    public UserSearch(String text, UserStatus status, String roleCode) {
        this(text, status, roleCode, null, null);
    }

    public static UserSearch none() {
        return new UserSearch(null, null, null);
    }
}
