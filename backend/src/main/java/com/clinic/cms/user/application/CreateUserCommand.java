package com.clinic.cms.user.application;

import java.util.Set;
import java.util.UUID;

public record CreateUserCommand(String email, String fullName, String temporaryPassword,
                                Set<String> roleCodes, UUID clinicId) {
}
