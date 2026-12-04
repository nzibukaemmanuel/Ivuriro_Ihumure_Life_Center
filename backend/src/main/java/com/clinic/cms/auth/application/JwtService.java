package com.clinic.cms.auth.application;

import com.clinic.cms.common.security.JwtAuthoritiesConverter;
import com.clinic.cms.common.security.JwtProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues short-lived access tokens. Takes plain values (not the User entity) so the auth module
 * does not depend on the user module's internals.
 * Trade-off: permissions are embedded in the token, so a role change takes effect when the
 * token expires (at most the access TTL, 15 minutes by default). Deactivated users are blocked
 * immediately at refresh time.
 * Tokens carry only the user id and permission codes: no name, email or any patient data.
 */
@Service
@RequiredArgsConstructor
public class JwtService {

    private final JwtEncoder encoder;
    private final JwtProperties props;
    private final Clock clock;

    public AccessToken issueAccessToken(UUID userId, Collection<String> permissions, boolean mustChangePassword) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(props.accessTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.issuer())
                .subject(userId.toString())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(JwtAuthoritiesConverter.PERMISSIONS_CLAIM, permissions.stream().sorted().toList())
                .claim(JwtAuthoritiesConverter.MUST_CHANGE_CLAIM, mustChangePassword)
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new AccessToken(token, expiresAt);
    }
}
