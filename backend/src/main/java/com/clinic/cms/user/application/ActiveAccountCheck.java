package com.clinic.cms.user.application;

import com.clinic.cms.common.security.AccountStatusCheck;
import com.clinic.cms.user.domain.UserStatus;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.UUID;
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
}
