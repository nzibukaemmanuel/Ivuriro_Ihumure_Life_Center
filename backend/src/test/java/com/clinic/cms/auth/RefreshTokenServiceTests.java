package com.clinic.cms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.application.AuthEvent;
import com.clinic.cms.auth.application.InvalidRefreshTokenException;
import com.clinic.cms.auth.application.IssuedRefreshToken;
import com.clinic.cms.auth.application.RefreshTokenService;
import com.clinic.cms.auth.domain.RefreshToken;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * Deliberately NOT @Transactional: the reuse-detection guarantee is that the family revocation is
 * COMMITTED even though rotate() then throws, which a test-wide transaction would hide.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@RecordApplicationEvents
class RefreshTokenServiceTests {

    @Autowired RefreshTokenService service;
    @Autowired RefreshTokenRepository tokens;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired ApplicationEvents events;

    private UUID userId;

    @BeforeEach
    void createUser() {
        userId = userService.createUser(new CreateUserCommand("rt@clinic.test", "RT", "correct horse battery staple",
                Set.of("NURSE"), null)).getId();
    }

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    @Test
    void storesOnlyAHashOfTheToken() {
        IssuedRefreshToken issued = service.startSession(userId);

        assertThat(issued.rawValue()).hasSizeGreaterThanOrEqualTo(40);
        assertThat(tokens.findAll()).singleElement()
                .satisfies(t -> assertThat(t.getTokenHash()).hasSize(64).doesNotContain(issued.rawValue()));
    }

    @Test
    void rotationRevokesTheOldTokenAndKeepsTheFamily() {
        IssuedRefreshToken first = service.startSession(userId);

        RefreshTokenService.Rotation rotation = service.rotate(first.rawValue());

        assertThat(rotation.userId()).isEqualTo(userId);
        assertThat(rotation.next().rawValue()).isNotEqualTo(first.rawValue());
        List<RefreshToken> all = tokens.findAll();
        assertThat(all).hasSize(2);
        assertThat(all.stream().map(RefreshToken::getFamilyId).distinct()).hasSize(1);
        assertThat(all.stream().filter(RefreshToken::isRevoked)).hasSize(1);
    }

    @Test
    void reusingAnOldTokenRevokesTheWholeFamilyAndTheRevocationIsCommitted() {
        IssuedRefreshToken first = service.startSession(userId);
        IssuedRefreshToken second = service.rotate(first.rawValue()).next();

        // An attacker (or a stale client) replays the first token.
        assertThatThrownBy(() -> service.rotate(first.rawValue())).isInstanceOf(InvalidRefreshTokenException.class);

        assertThat(tokens.findAll()).allMatch(RefreshToken::isRevoked);
        assertThat(events.stream(AuthEvent.RefreshReuseDetected.class)).hasSize(1);
        // The newer token died with its family, even though its holder did nothing wrong.
        assertThatThrownBy(() -> service.rotate(second.rawValue())).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void unknownBlankAndOversizedTokensAreRejected() {
        assertThatThrownBy(() -> service.rotate("not-a-real-token")).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate("")).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate(null)).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate("x".repeat(500))).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void expiredTokenIsRejected() {
        String raw = "expired-token-value-for-test";
        tokens.save(new RefreshToken(userId, UUID.randomUUID(), sha256(raw), Instant.now().minusSeconds(5)));

        assertThatThrownBy(() -> service.rotate(raw)).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void revokeEndsTheSessionIdempotently() {
        IssuedRefreshToken issued = service.startSession(userId);

        assertThat(service.revoke(issued.rawValue())).contains(userId);
        assertThat(service.revoke("unknown")).isEmpty();
        assertThatThrownBy(() -> service.rotate(issued.rawValue())).isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void revokeAllForUserEndsEverySession() {
        IssuedRefreshToken a = service.startSession(userId);
        IssuedRefreshToken b = service.startSession(userId);

        service.revokeAllForUser(userId);

        assertThatThrownBy(() -> service.rotate(a.rawValue())).isInstanceOf(InvalidRefreshTokenException.class);
        assertThatThrownBy(() -> service.rotate(b.rawValue())).isInstanceOf(InvalidRefreshTokenException.class);
    }

    private static String sha256(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
