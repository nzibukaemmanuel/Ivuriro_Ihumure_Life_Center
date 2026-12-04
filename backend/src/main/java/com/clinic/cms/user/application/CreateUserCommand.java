package com.clinic.cms.user.application;

import com.clinic.cms.user.domain.StaffDetails;
import java.util.Set;
import java.util.UUID;

/** {@code actorId} is the administrator creating the account; null for the system bootstrap. */
public record CreateUserCommand(String email, String fullName, String temporaryPassword,
                                Set<String> roleCodes, UUID clinicId, UUID actorId, StaffDetails details) {

    public CreateUserCommand(String email, String fullName, String temporaryPassword,
                             Set<String> roleCodes, UUID clinicId, UUID actorId) {
        this(email, fullName, temporaryPassword, roleCodes, clinicId, actorId, StaffDetails.NONE);
    }

    public CreateUserCommand(String email, String fullName, String temporaryPassword,
                             Set<String> roleCodes, UUID clinicId) {
        this(email, fullName, temporaryPassword, roleCodes, clinicId, null, StaffDetails.NONE);
    }
}
