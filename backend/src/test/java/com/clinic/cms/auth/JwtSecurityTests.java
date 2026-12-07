package com.clinic.cms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.application.AccessToken;
import com.clinic.cms.auth.application.JwtService;
import com.clinic.cms.common.security.JwtConfig;
import com.clinic.cms.common.security.JwtProperties;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.clinic.cms.support.AuthTestSupport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class JwtSecurityTests {

    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;
    @Autowired JwtDecoder decoder;
    @Autowired UserService userService;
    @Autowired UserRepository users;

    /** Tokens are only honoured for accounts that exist and are active, so these tests sign in a real one. */
    private UUID activeAccount() {
        return AuthTestSupport.activeUser(userService, "jwt-" + UUID.randomUUID() + "@clinic.test", "ADMINISTRATOR").getId();
    }

    @AfterEach
    void cleanUp() {
        users.deleteAll();
    }

    private String bearer(AccessToken t) {
        return "Bearer " + t.value();
    }

    @Test
    void issuedTokenCarriesSubjectAndPermissionsOnly() {
        UUID id = activeAccount();
        Jwt jwt = decoder.decode(jwtService.issueAccessToken(id, List.of("USER_WRITE", "USER_READ"), false).value());

        assertThat(jwt.getSubject()).isEqualTo(id.toString());
        assertThat(jwt.getClaimAsStringList("perm")).containsExactly("USER_READ", "USER_WRITE");
        assertThat(jwt.getClaims()).doesNotContainKeys("email", "name");
    }

    @Test
    void missingTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/probe/authenticated")).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageAndTamperedTokensAreUnauthorized() throws Exception {
        mvc.perform(get("/probe/authenticated").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());

        String valid = jwtService.issueAccessToken(UUID.randomUUID(), List.of("USER_WRITE"), false).value();
        String tampered = valid.substring(0, valid.length() - 2) + (valid.endsWith("AA") ? "BB" : "AA");
        mvc.perform(get("/probe/user-write").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void whatAPersonMayDoComesFromTheirCurrentRolesNotFromWhatTheTokenClaims() throws Exception {
        // An administrator is allowed whatever the token says; a nurse is refused even if the token claims USER_WRITE.
        AccessToken allowed = jwtService.issueAccessToken(activeAccount(), List.of(), false);
        UUID nurse = AuthTestSupport.activeUser(userService, "jwt-" + UUID.randomUUID() + "@clinic.test", "NURSE").getId();
        AccessToken denied = jwtService.issueAccessToken(nurse, List.of("USER_WRITE"), false);

        mvc.perform(get("/probe/user-write").header("Authorization", bearer(allowed))).andExpect(status().isOk());
        mvc.perform(get("/probe/user-write").header("Authorization", bearer(denied))).andExpect(status().isForbidden());
    }

    @Test
    void userWhoMustChangePasswordHasNoPermissions() throws Exception {
        AccessToken restricted = jwtService.issueAccessToken(activeAccount(), List.of("USER_WRITE"), true);

        mvc.perform(get("/probe/authenticated").header("Authorization", bearer(restricted)))
                .andExpect(status().isOk());
        mvc.perform(get("/probe/user-write").header("Authorization", bearer(restricted)))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredTokenIsRejected() {
        JwtProperties props = new JwtProperties("test-only-secret-that-is-at-least-32-bytes-long",
                "clinic-cms", Duration.ofMinutes(15));
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofHours(1)), ZoneOffset.UTC);
        JwtService old = new JwtService(new JwtConfig().jwtEncoder(props), props, past);

        String expired = old.issueAccessToken(UUID.randomUUID(), List.of(), false).value();

        assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFromAnotherIssuerOrKeyIsRejected() {
        JwtProperties otherIssuer = new JwtProperties("test-only-secret-that-is-at-least-32-bytes-long",
                "someone-else", Duration.ofMinutes(15));
        JwtProperties otherKey = new JwtProperties("a-completely-different-secret-of-32-bytes!!",
                "clinic-cms", Duration.ofMinutes(15));

        for (JwtProperties p : List.of(otherIssuer, otherKey)) {
            JwtService foreign = new JwtService(new JwtConfig().jwtEncoder(p), p, Clock.systemUTC());
            String token = foreign.issueAccessToken(UUID.randomUUID(), List.of("USER_WRITE"), false).value();
            assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
        }
    }

    @Test
    void weakOrMissingSecretPreventsStartup() {
        assertThatThrownBy(() -> new JwtProperties("too-short", "clinic-cms", Duration.ofMinutes(15)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtProperties(null, "clinic-cms", Duration.ofMinutes(15)))
                .isInstanceOf(IllegalStateException.class);
    }
}
