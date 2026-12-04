package com.clinic.cms.user.application;

import java.util.Set;
import java.util.UUID;

/** Read-only view of a user for other modules (auth). Contains no password material. */
public record UserSnapshot(UUID id, String email, String fullName, boolean mustChangePassword,
                           Set<String> roles, Set<String> permissions) {
}
