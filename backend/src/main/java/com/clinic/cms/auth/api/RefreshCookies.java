package com.clinic.cms.auth.api;

import com.clinic.cms.auth.application.IssuedRefreshToken;
import com.clinic.cms.common.security.AuthProperties;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Builds the refresh cookie. HttpOnly: scripts (including injected ones) cannot read it.
 * SameSite=Strict: browsers do not send it on cross-site requests. Path-scoped: it is sent only to
 * the auth endpoints, not with every API call.
 */
@Component
class RefreshCookies {

    static final String PATH = "/api/v1/auth";

    private final AuthProperties props;
    private final Clock clock;

    RefreshCookies(AuthProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
    }

    String name() {
        return props.cookieName();
    }

    String issue(IssuedRefreshToken token) {
        Duration maxAge = Duration.between(clock.instant(), token.expiresAt());
        return build(token.rawValue(), maxAge);
    }

    String clear() {
        return build("", Duration.ZERO);
    }

    private String build(String value, Duration maxAge) {
        return ResponseCookie.from(props.cookieName(), value)
                .httpOnly(true)
                .secure(props.cookieSecure())
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
