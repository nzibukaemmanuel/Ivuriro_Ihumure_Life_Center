package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.UserStatus;

/** Optional filters; null or blank means "no filter". {@code text} matches email or full name. */
public record UserSearch(String text, UserStatus status, String roleCode) {

    public static UserSearch none() {
        return new UserSearch(null, null, null);
    }
}
