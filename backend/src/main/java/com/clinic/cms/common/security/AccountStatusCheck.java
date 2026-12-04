package com.clinic.cms.common.security;

import java.util.UUID;

/**
 * Asked on every request that carries an access token, so an account that has been deactivated loses access at once
 * instead of when its token expires. Implemented by the user module; common code does not depend on user tables.
 */
public interface AccountStatusCheck {

    /** True while the account exists and is active. */
    boolean isActive(UUID userId);
}
