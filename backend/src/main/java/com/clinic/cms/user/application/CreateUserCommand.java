package com.clinic.cms.user.application;

import java.util.Set;
import java.util.UUID;

/** {@code actorId} is the administrator creating the account; null for the system bootstrap. */
public record CreateUserCommand(String email, String fullName, String temporaryPassword,
                                Set<String> roleCodes, UUID clinicId, UUID actorId) {

    public CreateUserCommand(String email, String fullName, String temporaryPassword,
                             Set<String> roleCodes, UUID clinicId) {
        this(email, fullName, temporaryPassword, roleCodes, clinicId, null);
    }
}
