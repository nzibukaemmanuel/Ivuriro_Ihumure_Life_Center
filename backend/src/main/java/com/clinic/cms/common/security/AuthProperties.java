package com.clinic.cms.common.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Session and abuse-protection settings.
 *
 * @param refreshTtl            how long a refresh token (and so a login session) lasts
 * @param cookieName            name of the HttpOnly refresh cookie
 * @param cookieSecure          send the cookie over HTTPS only; keep true except for plain-HTTP experiments
 * @param loginRatePerMinute    login attempts allowed per client IP per minute
 * @param refreshRatePerMinute  refresh calls allowed per client IP per minute
 */
@ConfigurationProperties("cms.auth")
public record AuthProperties(@DefaultValue("7d") Duration refreshTtl,
                             @DefaultValue("cms_refresh") String cookieName,
                             @DefaultValue("true") boolean cookieSecure,
                             @DefaultValue("10") int loginRatePerMinute,
                             @DefaultValue("30") int refreshRatePerMinute) {

    public AuthProperties {
        if (refreshTtl.isNegative() || refreshTtl.isZero()) {
            throw new IllegalStateException("cms.auth.refresh-ttl must be positive");
        }
        if (loginRatePerMinute < 1 || refreshRatePerMinute < 1) {
            throw new IllegalStateException("cms.auth rate limits must be at least 1 per minute");
        }
    }
}
