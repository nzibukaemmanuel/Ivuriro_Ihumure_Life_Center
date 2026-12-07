package com.clinic.cms.user.application;

import com.clinic.cms.common.security.AccountStatusCheck;
import com.clinic.cms.user.domain.UserStatus;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** One primary-key lookup per request: cheap, and it makes deactivation take effect immediately. */
@Component
@RequiredArgsConstructor
class ActiveAccountCheck implements AccountStatusCheck {

    private final UserRepository users;

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID userId) {
        return users.existsByIdAndStatus(userId, UserStatus.ACTIVE);
    }

    /** Read fresh on every request, so taking a role away (or giving one) works at once, not at the next sign-in. */
    @Override
    @Transactional(readOnly = true)
    public Set<String> permissionsOf(UUID userId) {
        return users.findWithRolesById(userId).filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .map(u -> u.getRoles().stream().flatMap(r -> r.getPermissions().stream()).map(p -> p.getCode()).collect(Collectors.toSet()))
                .orElse(Set.of());
    }
}
