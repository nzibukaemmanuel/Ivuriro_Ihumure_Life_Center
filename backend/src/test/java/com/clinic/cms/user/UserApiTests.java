package com.clinic.cms.user;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static com.clinic.cms.support.AuthTestSupport.login;
import static com.clinic.cms.support.AuthTestSupport.refreshCookie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** HTTP-level checks of account administration: who may call what, and what the API returns. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class UserApiTests {

    private static final String ADMIN = "admin@clinic.test";
    private static final String CREATE_BODY =
            "{\"email\":\"%s\",\"fullName\":\"%s\",\"temporaryPassword\":\"%s\",\"roleCodes\":[%s],"
                    + "\"phone\":\"0700123456\",\"nationalId\":\"%s\",\"jobTitle\":\"Registered Nurse\",\"department\":\"Nursing\"}";
    private static final java.util.concurrent.atomic.AtomicInteger NIN = new java.util.concurrent.atomic.AtomicInteger(1000);

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    private String adminAuth;

    @BeforeEach
    void signInAdmin() throws Exception {
        activeUser(userService, ADMIN, "ADMINISTRATOR");
        adminAuth = bearer(mvc, ADMIN, PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    private String createBody(String email, String name, String password, String... roles) {
        String json = String.join(",", java.util.Arrays.stream(roles).map(r -> "\"" + r + "\"").toList());
        return CREATE_BODY.formatted(email, name, password, json, "CM%012d".formatted(NIN.incrementAndGet()));
    }

    private MvcResult createUser(String email, String role) throws Exception {
        return mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody(email, "Created " + role, "temporary passphrase two", role))).andReturn();
    }

    private static String idOf(MvcResult r) throws Exception {
        return JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }

    // ---- authorisation matrix ----

    @Test
    void anonymousCallersAreRejected() throws Exception {
        mvc.perform(get("/api/v1/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/roles")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(createBody("x@clinic.test", "X", "temporary passphrase two", "NURSE")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clinicalAndFrontDeskRolesCannotAdministerUsers() throws Exception {
        UUID target = UUID.fromString(idOf(createUser("target@clinic.test", "NURSE")));
        for (String role : List.of("NURSE", "DOCTOR", "RECEPTIONIST")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            String auth = bearer(mvc, email, PASSWORD);

            mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/users/" + target).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/roles").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody("n" + role + "@clinic.test", "N", "temporary passphrase two", "NURSE")))
                    .andExpect(status().isForbidden());
            mvc.perform(put("/api/v1/users/" + target).header(HttpHeaders.AUTHORIZATION, auth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"fullName\":\"Hacked\",\"roleCodes\":[\"ADMINISTRATOR\"]}"))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users/" + target + "/deactivate").header(HttpHeaders.AUTHORIZATION, auth))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/users/" + target + "/reset-password").header(HttpHeaders.AUTHORIZATION, auth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"temporaryPassword\":\"attacker chosen phrase\"}"))
                    .andExpect(status().isForbidden());
        }
        // Nothing was changed by the rejected calls.
        mvc.perform(get("/api/v1/users/" + target).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles[0]").value("NURSE"));
    }

    @Test
    void administratorWhoMustStillChangePasswordHasNoAdminAccess() throws Exception {
        userService.createUser(new CreateUserCommand("fresh@clinic.test", "Fresh", "temporary passphrase two",
                Set.of("ADMINISTRATOR"), null));
        String restricted = bearer(mvc, "fresh@clinic.test", "temporary passphrase two");

        mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, restricted)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/roles").header(HttpHeaders.AUTHORIZATION, restricted)).andExpect(status().isForbidden());
    }

    // ---- administrator flows ----

    @Test
    void createReadUpdateRoundTrip() throws Exception {
        MvcResult created = createUser("doc@clinic.test", "DOCTOR");
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        String id = idOf(created);
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith("/api/v1/users/" + id);
        assertThat(created.getResponse().getContentAsString().toLowerCase())
                .doesNotContain("passwordhash", "argon2", "temporary passphrase");
        assertThat((String) JsonPath.read(created.getResponse().getContentAsString(), "$.createdAt")).isNotBlank();

        mvc.perform(get("/api/v1/users/" + id).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("doc@clinic.test"))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.roles[0]").value("DOCTOR"));

        mvc.perform(put("/api/v1/users/" + id).header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Renamed Doctor\",\"roleCodes\":[\"DOCTOR\",\"NURSE\"],\"phone\":\"0700123456\","
                                + "\"nationalId\":\"CM000000009999\",\"jobTitle\":\"Medical Officer\",\"department\":\"Outpatient (OPD)\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Renamed Doctor"))
                .andExpect(jsonPath("$.roles.length()").value(2));
    }

    @Test
    void deactivationEndsExistingSessionsAndBlocksLoginUntilReactivated() throws Exception {
        activeUser(userService, "worker@clinic.test", "NURSE");
        MvcResult session = login(mvc, "worker@clinic.test", PASSWORD);
        String cookie = refreshCookie(session);
        String id = JsonPath.read(mvc.perform(get("/api/v1/users").param("search", "worker")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)).andReturn().getResponse().getContentAsString(),
                "$.content[0].id");

        mvc.perform(post("/api/v1/users/" + id + "/deactivate").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));

        assertThat(mvc.perform(post("/api/v1/auth/refresh").header("X-CMS-Client", "web")
                .cookie(new Cookie("cms_refresh", cookie))).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(login(mvc, "worker@clinic.test", PASSWORD).getResponse().getStatus()).isEqualTo(401);

        mvc.perform(post("/api/v1/users/" + id + "/activate").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertThat(login(mvc, "worker@clinic.test", PASSWORD).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void passwordResetInvalidatesOldPasswordAndSessionsAndForcesChange() throws Exception {
        activeUser(userService, "forgot@clinic.test", "NURSE");
        String cookie = refreshCookie(login(mvc, "forgot@clinic.test", PASSWORD));
        String id = JsonPath.read(mvc.perform(get("/api/v1/users").param("search", "forgot")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth)).andReturn().getResponse().getContentAsString(),
                "$.content[0].id");

        mvc.perform(post("/api/v1/users/" + id + "/reset-password").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"temporaryPassword\":\"a brand new temporary phrase\"}"))
                .andExpect(status().isNoContent());

        assertThat(mvc.perform(post("/api/v1/auth/refresh").header("X-CMS-Client", "web")
                .cookie(new Cookie("cms_refresh", cookie))).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(login(mvc, "forgot@clinic.test", PASSWORD).getResponse().getStatus()).isEqualTo(401);
        MvcResult fresh = login(mvc, "forgot@clinic.test", "a brand new temporary phrase");
        assertThat(fresh.getResponse().getStatus()).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(fresh.getResponse().getContentAsString(), "$.mustChangePassword")).isTrue();
    }

    @Test
    void administratorCannotDeactivateThemselves() throws Exception {
        String myId = JsonPath.read(mvc.perform(get("/api/v1/auth/me")
                .header(HttpHeaders.AUTHORIZATION, adminAuth)).andReturn().getResponse().getContentAsString(), "$.id");

        mvc.perform(post("/api/v1/users/" + myId + "/deactivate").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SELF_DEACTIVATION"));
    }

    // ---- validation and errors ----

    @Test
    void invalidCreateRequestsReportFieldViolations() throws Exception {
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"fullName\":\"\",\"temporaryPassword\":\"x\",\"roleCodes\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations.length()").value(7)); // 3 bad fields plus 4 required details left out
    }

    @Test
    void businessRuleViolationsReturnConflictWithCodes() throws Exception {
        createUser("dup@clinic.test", "NURSE");

        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("DUP@clinic.test", "Dup", "temporary passphrase two", "NURSE")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"));
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("w@clinic.test", "W", "short", "NURSE")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("r@clinic.test", "R", "temporary passphrase two", "WIZARD")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("UNKNOWN_ROLE"));
    }

    @Test
    void unknownAndMalformedIdsAreHandledCleanly() throws Exception {
        mvc.perform(get("/api/v1/users/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/users/not-a-uuid").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        mvc.perform(get("/api/v1/users").param("status", "BOGUS").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isBadRequest());
    }

    // ---- listing ----

    @Test
    void listUsesAPagedEnvelopeCapsPageSizeAndRejectsUnapprovedSorts() throws Exception {
        createUser("a@clinic.test", "NURSE");
        createUser("b@clinic.test", "NURSE");

        mvc.perform(get("/api/v1/users").param("size", "1000").param("sort", "email,desc")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].email").value("b@clinic.test"));
        mvc.perform(get("/api/v1/users").param("size", "2").param("page", "1").param("sort", "email")
                        .header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/v1/users").param("sort", "passwordHash").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SORT"));
    }

    @Test
    void rolesEndpointListsRolesWithTheirPermissions() throws Exception {
        mvc.perform(get("/api/v1/roles").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, org.hamcrest.Matchers.containsString("json")))
                .andExpect(jsonPath("$[?(@.code=='ADMINISTRATOR')].permissions[0]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.code=='NURSE')].permissions[?(@=='USER_WRITE')]").isEmpty());
    }

    @Test
    void staffCanBeNarrowedToTheDaysTheirAccountWasCreated() throws Exception {
        createUser("dated@clinic.test", "NURSE");
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Kampala")).toString();
        String tomorrow = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Kampala")).plusDays(1).toString();

        mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth).param("createdFrom", today).param("createdTo", today)
                .param("search", "dated@")).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth).param("createdFrom", tomorrow)
                .param("search", "dated@")).andExpect(jsonPath("$.totalElements").value(0));
    }
}
