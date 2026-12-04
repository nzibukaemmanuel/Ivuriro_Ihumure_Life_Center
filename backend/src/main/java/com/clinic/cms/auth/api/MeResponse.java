package com.clinic.cms.auth.api;

import com.clinic.cms.user.application.UserSnapshot;
import java.util.Set;
import java.util.UUID;

public record MeResponse(UUID id, String email, String fullName, boolean mustChangePassword,
                         Set<String> roles, Set<String> permissions) {

    static MeResponse from(UserSnapshot u) {
        return new MeResponse(u.id(), u.email(), u.fullName(), u.mustChangePassword(), u.roles(), u.permissions());
    }
}
