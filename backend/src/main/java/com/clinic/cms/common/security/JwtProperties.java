package com.clinic.cms.common.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * JWT settings. The signing secret has no default on purpose: the application refuses to
 * start without a strong one, so a forgotten setting can never mean "tokens anyone can forge".
 */
@ConfigurationProperties("cms.security.jwt")
public record JwtProperties(String secret,
                            @DefaultValue("clinic-cms") String issuer,
                            @DefaultValue("15m") Duration accessTtl) {

    /** HS256 needs a key of at least 256 bits. */
    public static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "cms.security.jwt.secret (env CMS_JWT_SECRET) must be set to at least "
                            + MIN_SECRET_BYTES + " characters");
        }
        if (accessTtl.isNegative() || accessTtl.isZero()) {
            throw new IllegalStateException("cms.security.jwt.access-ttl must be positive");
        }
    }
}
