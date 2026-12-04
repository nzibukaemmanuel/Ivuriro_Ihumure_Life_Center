package com.clinic.cms.auth.application;

import com.clinic.cms.auth.domain.RefreshToken;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.common.security.AuthProperties;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refresh-token lifecycle: start a session, rotate on every use, detect reuse, revoke.
 * Rotation means a stolen token works at most once before the legitimate client's next refresh
 * exposes the theft (the old token comes back, so the whole family is revoked).
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository tokens;
    private final AuthProperties props;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public record Rotation(UUID userId, IssuedRefreshToken next) { }

    /** Starts a new session family (a login). */
    @Transactional
    public IssuedRefreshToken startSession(UUID userId) {
        return issue(userId, UUID.randomUUID());
    }

    /**
     * Exchanges a valid token for a new one in the same family.
     * {@code noRollbackFor}: when reuse is detected we must COMMIT the family revocation even
     * though we then throw; otherwise the protection would be rolled back with the error.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Rotation rotate(String rawToken) {
        RefreshToken current = find(rawToken, true).orElseThrow(InvalidRefreshTokenException::new);
        Instant now = clock.instant();

        if (current.isRevoked()) {
            tokens.revokeFamily(current.getFamilyId(), now);
            events.publishEvent(new AuthEvent.RefreshReuseDetected(current.getUserId(), current.getFamilyId()));
            throw new InvalidRefreshTokenException();
        }
        if (current.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }
        current.revoke(now);
        return new Rotation(current.getUserId(), issue(current.getUserId(), current.getFamilyId()));
    }

    /** Idempotent logout of one session; returns the user id if the token was known. */
    @Transactional
    public Optional<UUID> revoke(String rawToken) {
        return find(rawToken, true).map(t -> {
            tokens.revokeFamily(t.getFamilyId(), clock.instant());
            return t.getUserId();
        });
    }

    /** Ends every session of a user (password change, deactivation). */
    @Transactional
    public void revokeAllForUser(UUID userId) {
        tokens.revokeAllForUser(userId, clock.instant());
    }

    private Optional<RefreshToken> find(String rawToken, boolean forUpdate) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 200) {
            return Optional.empty();
        }
        String hash = TokenHasher.sha256Hex(rawToken);
        return forUpdate ? tokens.findForUpdateByTokenHash(hash) : tokens.findByTokenHash(hash);
    }

    private IssuedRefreshToken issue(UUID userId, UUID familyId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(props.refreshTtl());
        tokens.save(new RefreshToken(userId, familyId, TokenHasher.sha256Hex(raw), expiresAt));
        return new IssuedRefreshToken(raw, expiresAt);
    }
}
