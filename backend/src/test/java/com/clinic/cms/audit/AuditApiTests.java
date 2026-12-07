package com.clinic.cms.audit;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static com.clinic.cms.support.AuthTestSupport.login;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.Set;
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
import org.springframework.test.web.servlet.ResultActions;

/** Proves that real actions leave audit entries, that only AUDIT_READ holders can read them, and that no PII leaks in. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuditApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    private String adminAuth;
    private String adminId;

    @BeforeEach
    void signInAdmin() throws Exception {
        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        adminAuth = bearer(mvc, "auditor@clinic.test", PASSWORD);
        adminId = JsonPath.read(mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll(); // audit rows stay: the table is append-only
    }

    private ResultActions audit(String... queryPairs) throws Exception {
        var req = get("/api/v1/audit-logs").header(HttpHeaders.AUTHORIZATION, adminAuth);
        for (int i = 0; i < queryPairs.length; i += 2) {
            req.param(queryPairs[i], queryPairs[i + 1]);
        }
        return mvc.perform(req);
    }

    private static final java.util.concurrent.atomic.AtomicInteger NIN = new java.util.concurrent.atomic.AtomicInteger(5000);

    private String createUserViaApi(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, adminAuth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"fullName\":\"Audited Person\","
                                + "\"temporaryPassword\":\"temporary passphrase two\",\"roleCodes\":[\"NURSE\"],\"phone\":\"0700123456\","
                                + "\"nationalId\":\"CM%012d\",\"jobTitle\":\"Registered Nurse\",\"department\":\"Nursing\"}"
                                        .formatted(NIN.incrementAndGet())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    // ---- who may read ----

    @Test
    void onlyHoldersOfAuditReadMaySeeTheLog() throws Exception {
        mvc.perform(get("/api/v1/audit-logs")).andExpect(status().isUnauthorized());
        for (String role : List.of("NURSE", "DOCTOR", "RECEPTIONIST")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            mvc.perform(get("/api/v1/audit-logs").header(HttpHeaders.AUTHORIZATION, bearer(mvc, email, PASSWORD)))
                    .andExpect(status().isForbidden());
        }
        userService.createUser(new CreateUserCommand("new@clinic.test", "New", "temporary passphrase two",
                Set.of("ADMINISTRATOR"), null));
        mvc.perform(get("/api/v1/audit-logs").header(HttpHeaders.AUTHORIZATION,
                        bearer(mvc, "new@clinic.test", "temporary passphrase two")))
                .andExpect(status().isForbidden());
        audit().andExpect(status().isOk());
    }

    @Test
    void entriesCarryTheActorsNameAndTheFilterListsShowWhatCanBeFiltered() throws Exception {
        String newId = createUserViaApi("named@clinic.test");

        audit("entityId", newId).andExpect(jsonPath("$.content[0].actorName").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())));
        mvc.perform(get("/api/v1/audit-logs/filters").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actions").value(org.hamcrest.Matchers.hasItem("USER_CREATED")))
                .andExpect(jsonPath("$.entityTypes").value(org.hamcrest.Matchers.hasItem("USER")))
                .andExpect(jsonPath("$.actors[?(@.id=='" + adminId + "')]").isNotEmpty());

        activeUser(userService, "nosy@clinic.test", "NURSE");
        String nurse = bearer(mvc, "nosy@clinic.test", PASSWORD);
        mvc.perform(get("/api/v1/audit-logs/filters").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit-logs/filters")).andExpect(status().isUnauthorized());
    }

    // ---- what gets recorded ----

    @Test
    void administrationAndLoginActivityIsRecordedWithActorEntityAndIp() throws Exception {
        String newId = createUserViaApi("audited@clinic.test");
        login(mvc, "audited@clinic.test", "wrong password here");

        audit("entityId", newId, "sort", "occurredAt,asc")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].action").value("USER_CREATED"))
                .andExpect(jsonPath("$.content[0].actorId").value(adminId))
                .andExpect(jsonPath("$.content[0].entityType").value("USER"))
                .andExpect(jsonPath("$.content[1].action").value("LOGIN_FAILED"))
                .andExpect(jsonPath("$.content[1].actorId").doesNotExist())
                .andExpect(jsonPath("$.content[1].ipAddress").isNotEmpty())
                // details come back as a real JSON object, not an escaped string
                .andExpect(jsonPath("$.content[1].details.reason").value("BAD_CREDENTIALS"));
    }

    @Test
    void successfulLoginAndLockoutAreRecorded() throws Exception {
        activeUser(userService, "lockme@clinic.test", "NURSE");
        String id = JsonPath.read(mvc.perform(get("/api/v1/users").param("search", "lockme")
                .header(HttpHeaders.AUTHORIZATION, adminAuth)).andReturn().getResponse().getContentAsString(),
                "$.content[0].id");
        login(mvc, "lockme@clinic.test", PASSWORD);
        for (int i = 0; i < 5; i++) {
            login(mvc, "lockme@clinic.test", "wrong password " + i);
        }

        audit("entityId", id, "action", "LOGIN_SUCCEEDED").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorId").value(id));
        audit("entityId", id, "action", "LOGIN_FAILED").andExpect(jsonPath("$.totalElements").value(5));
        audit("entityId", id, "action", "ACCOUNT_LOCKED").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void deactivationAndPasswordResetAreAttributedToTheAdministrator() throws Exception {
        String id = createUserViaApi("target@clinic.test");
        mvc.perform(post("/api/v1/users/" + id + "/deactivate").header(HttpHeaders.AUTHORIZATION, adminAuth))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/users/" + id + "/reset-password").header(HttpHeaders.AUTHORIZATION, adminAuth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"temporaryPassword\":\"a brand new temporary phrase\"}")).andExpect(status().isNoContent());

        audit("entityId", id, "action", "USER_DEACTIVATED").andExpect(jsonPath("$.content[0].actorId").value(adminId));
        audit("entityId", id, "action", "USER_PASSWORD_RESET").andExpect(jsonPath("$.content[0].actorId").value(adminId));
    }

    @Test
    void entriesNeverContainEmailsOrPasswords() throws Exception {
        String id = createUserViaApi("secret.person@clinic.test");
        login(mvc, "secret.person@clinic.test", "my wrong password value");
        login(mvc, "nobody.such@clinic.test", "another wrong password");

        String all = audit("entityId", id).andReturn().getResponse().getContentAsString();
        String unknown = audit("action", "LOGIN_FAILED", "size", "100").andReturn().getResponse().getContentAsString();

        assertThat(all + unknown).doesNotContain("secret.person", "nobody.such", "wrong password", "temporary passphrase");
    }

    @Test
    void readingTheLogIsItselfRecordedWithFilterNamesOnly() throws Exception {
        String id = createUserViaApi("viewed@clinic.test");
        audit("entityId", id, "action", "USER_CREATED").andExpect(status().isOk());

        audit("action", "AUDIT_LOG_VIEWED", "actorId", adminId, "sort", "occurredAt,desc")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].details.entityId").value("set"))
                .andExpect(jsonPath("$.content[0].details.action").value("set"));
    }

    // ---- filtering, paging, sorting ----

    @Test
    void filtersByActorTimeRangeAndRejectsBadInput() throws Exception {
        String id = createUserViaApi("window@clinic.test");

        audit("actorId", adminId, "action", "USER_CREATED", "entityId", id)
                .andExpect(jsonPath("$.totalElements").value(1));
        audit("entityId", id, "from", Instant.now().plusSeconds(3600).toString())
                .andExpect(jsonPath("$.totalElements").value(0));
        audit("entityId", id, "to", Instant.now().minusSeconds(3600).toString())
                .andExpect(jsonPath("$.totalElements").value(0));
        audit("entityId", id, "from", Instant.now().minusSeconds(3600).toString(),
                "to", Instant.now().plusSeconds(3600).toString())
                .andExpect(jsonPath("$.totalElements").value(1));
        audit("from", Instant.now().toString(), "to", Instant.now().minusSeconds(60).toString())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RANGE"));
        audit("entityId", "not-a-uuid").andExpect(status().isBadRequest());
    }

    @Test
    void pagesCapsPageSizeAndOnlySortsByTime() throws Exception {
        String id = createUserViaApi("paged@clinic.test");
        for (int i = 0; i < 3; i++) {
            login(mvc, "paged@clinic.test", "wrong password " + i);
        }

        audit("entityId", id, "size", "2", "page", "1", "sort", "occurredAt,asc")
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));
        audit("size", "5000").andExpect(jsonPath("$.size").value(100));
        audit("entityId", id, "sort", "details,asc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT"));

        // Newest first by default.
        audit("entityId", id).andExpect(jsonPath("$.content[0].action").value("LOGIN_FAILED"));
    }

    @Test
    void sqlMetacharactersInFiltersAreTreatedAsPlainValues() throws Exception {
        audit("action", "x' OR '1'='1").andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        audit("entityType", "'; DROP TABLE audit_log; --").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        audit().andExpect(status().isOk()); // table still there
    }
}
