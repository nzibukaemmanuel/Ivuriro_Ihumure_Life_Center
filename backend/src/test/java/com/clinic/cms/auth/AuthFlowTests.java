package com.clinic.cms.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.application.AuthEvent;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** End-to-end authentication flows over HTTP. Not @Transactional so commits and rollbacks are real. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class AuthFlowTests {

    private static final String TEMP = "temporary passphrase one";
    private static final String PASSWORD = "correct horse battery staple";
    private static final String CLIENT = "X-CMS-Client";
    private static final Pattern REFRESH_COOKIE = Pattern.compile("cms_refresh=([^;]*)");

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired ApplicationEvents events;

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    /** An account that has already completed its first-login password change. */
    private void activeUser(String email, String role) {
        User u = userService.createUser(new CreateUserCommand(email, "Test User", TEMP, Set.of(role), null));
        userService.changePassword(u.getId(), TEMP, PASSWORD);
    }

    private MvcResult login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
    }

    private static String refreshCookie(MvcResult r) {
        String header = r.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(header).isNotNull();
        Matcher m = REFRESH_COOKIE.matcher(header);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    private static String accessToken(MvcResult r) throws Exception {
        return JsonPath.read(r.getResponse().getContentAsString(), "$.accessToken");
    }

    private MvcResult refresh(String cookieValue) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").header(CLIENT, "web")
                .cookie(new Cookie("cms_refresh", cookieValue))).andReturn();
    }

    @Test
    void loginIssuesAccessTokenAndHardenedRefreshCookie() throws Exception {
        activeUser("nurse@clinic.test", "NURSE");

        MvcResult result = login("Nurse@Clinic.test", PASSWORD);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(cookie).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth", "Max-Age=");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(refreshCookie(result));

        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(result)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("nurse@clinic.test"))
                .andExpect(jsonPath("$.roles[0]").value("NURSE"))
                .andExpect(jsonPath("$.mustChangePassword").value(false));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveIdenticalResponses() throws Exception {
        activeUser("known@clinic.test", "NURSE");

        MvcResult wrong = login("known@clinic.test", "wrong password here");
        MvcResult unknown = login("nobody@clinic.test", "wrong password here");

        assertThat(wrong.getResponse().getStatus()).isEqualTo(401);
        assertThat(unknown.getResponse().getStatus()).isEqualTo(401);
        assertThat((String) JsonPath.read(wrong.getResponse().getContentAsString(), "$.code"))
                .isEqualTo("INVALID_CREDENTIALS");
        assertThat((String) JsonPath.read(wrong.getResponse().getContentAsString(), "$.message"))
                .isEqualTo(JsonPath.read(unknown.getResponse().getContentAsString(), "$.message"));
        assertThat(wrong.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void accountLocksAfterFiveFailuresEvenForTheCorrectPassword() throws Exception {
        activeUser("lock@clinic.test", "NURSE");
        for (int i = 0; i < 5; i++) {
            assertThat(login("lock@clinic.test", "wrong password " + i).getResponse().getStatus()).isEqualTo(401);
        }

        MvcResult correct = login("lock@clinic.test", PASSWORD);

        assertThat(correct.getResponse().getStatus()).isEqualTo(401);
        assertThat(events.stream(AuthEvent.AccountLocked.class)).hasSize(1);
        assertThat(events.stream(AuthEvent.LoginFailed.class)).hasSize(6);
    }

    @Test
    void refreshRotatesTheCookieAndReplayingTheOldOneKillsTheSession() throws Exception {
        activeUser("rot@clinic.test", "NURSE");
        String first = refreshCookie(login("rot@clinic.test", PASSWORD));

        MvcResult rotated = refresh(first);
        assertThat(rotated.getResponse().getStatus()).isEqualTo(200);
        String second = refreshCookie(rotated);
        assertThat(second).isNotEqualTo(first);
        assertThat(accessToken(rotated)).isNotBlank();

        // Replay of the already-used first token: rejected, cookie cleared, family revoked.
        MvcResult replay = refresh(first);
        assertThat(replay.getResponse().getStatus()).isEqualTo(401);
        assertThat(replay.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(events.stream(AuthEvent.RefreshReuseDetected.class)).hasSize(1);

        // The newer token died with its family.
        assertThat(refresh(second).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void refreshRequiresTheClientHeaderAndACookie() throws Exception {
        activeUser("hdr@clinic.test", "NURSE");
        String cookie = refreshCookie(login("hdr@clinic.test", PASSWORD));

        mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("cms_refresh", cookie)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/refresh").header(CLIENT, "web"))
                .andExpect(status().isUnauthorized());
        // The rejected forged request did not consume the real token.
        assertThat(refresh(cookie).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void logoutRevokesTheSessionAndClearsTheCookie() throws Exception {
        activeUser("out@clinic.test", "NURSE");
        String cookie = refreshCookie(login("out@clinic.test", PASSWORD));

        MvcResult out = mvc.perform(post("/api/v1/auth/logout").header(CLIENT, "web")
                .cookie(new Cookie("cms_refresh", cookie))).andReturn();

        assertThat(out.getResponse().getStatus()).isEqualTo(204);
        assertThat(out.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(refresh(cookie).getResponse().getStatus()).isEqualTo(401);
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountCannotRefreshAnExistingSession() throws Exception {
        activeUser("gone@clinic.test", "NURSE");
        String cookie = refreshCookie(login("gone@clinic.test", PASSWORD));

        User u = users.findByEmail("gone@clinic.test").orElseThrow();
        u.deactivate();
        users.save(u);

        assertThat(refresh(cookie).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void firstLoginIsRestrictedUntilPasswordChangeThenSessionsAreReplaced() throws Exception {
        userService.createUser(new CreateUserCommand("new@clinic.test", "New", TEMP, Set.of("ADMINISTRATOR"), null));
        MvcResult first = login("new@clinic.test", TEMP);
        assertThat((Boolean) JsonPath.read(first.getResponse().getContentAsString(), "$.mustChangePassword")).isTrue();
        String oldRefresh = refreshCookie(first);

        mvc.perform(post("/api/v1/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken(first))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + TEMP + "\",\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        assertThat(refresh(oldRefresh).getResponse().getStatus()).isEqualTo(401);
        assertThat(login("new@clinic.test", TEMP).getResponse().getStatus()).isEqualTo(401);
        assertThat(login("new@clinic.test", PASSWORD).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void changePasswordChecksCurrentPasswordAndPolicy() throws Exception {
        activeUser("pw@clinic.test", "NURSE");
        String token = accessToken(login("pw@clinic.test", PASSWORD));

        mvc.perform(post("/api/v1/auth/change-password").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"not the current one\",\"newPassword\":\"another long passphrase\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        mvc.perform(post("/api/v1/auth/change-password").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"short\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        mvc.perform(post("/api/v1/auth/change-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"a\",\"newPassword\":\"b\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidLoginInputIsRejectedCleanly() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void successfulLoginIsRecordedWithoutPersonalData() throws Exception {
        activeUser("evt@clinic.test", "NURSE");
        login("evt@clinic.test", PASSWORD);

        assertThat(events.stream(AuthEvent.LoginSucceeded.class)).singleElement()
                .satisfies(e -> assertThat(e.toString()).doesNotContain("evt@clinic.test", PASSWORD));
    }
}
