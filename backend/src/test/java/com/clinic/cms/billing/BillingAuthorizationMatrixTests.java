package com.clinic.cms.billing;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Every billing endpoint and exactly which roles may call it. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class BillingAuthorizationMatrixTests {

    private static final String ADMIN = "ADMINISTRATOR";
    private static final String DESK = "RECEPTIONIST";
    private static final String NURSE = "NURSE";
    private static final String DOCTOR = "DOCTOR";
    private static final String ACCOUNTANT = "ACCOUNTANT";

    private record Endpoint(HttpMethod method, String path, Set<String> allowed) { }

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    private final Map<String, String> tokenByRole = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        for (String role : new String[] {ADMIN, DESK, NURSE, DOCTOR, ACCOUNTANT}) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            tokenByRole.put(role, bearer(mvc, email, PASSWORD));
        }
    }

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    private Endpoint[] endpoints() {
        String any = "00000000-0000-0000-0000-000000000000";
        String b = "/api/v1/billing";
        Set<String> readers = Set.of(ADMIN, ACCOUNTANT);
        Set<String> writers = Set.of(ACCOUNTANT);
        Set<String> payers = Set.of(ACCOUNTANT, ADMIN);
        return new Endpoint[] {
            new Endpoint(HttpMethod.GET, b + "/debtors", readers),
            new Endpoint(HttpMethod.GET, b + "/patients/" + any, readers),
            new Endpoint(HttpMethod.POST, b + "/patients/" + any + "/charges", writers),
            new Endpoint(HttpMethod.POST, b + "/patients/" + any + "/payments", payers),
            new Endpoint(HttpMethod.POST, b + "/patients/" + any + "/refunds", writers),
            new Endpoint(HttpMethod.POST, b + "/entries/" + any + "/reverse", writers),
            new Endpoint(HttpMethod.GET, b + "/cash-up?date=2026-12-01", readers),
            new Endpoint(HttpMethod.GET, b + "/patients/" + any + "/statement", readers),
            new Endpoint(HttpMethod.GET, b + "/patients/" + any + "/visits", readers),
            new Endpoint(HttpMethod.GET, b + "/entries/" + any + "/receipt", readers),
            new Endpoint(HttpMethod.GET, b + "/visits/" + any + "/invoice", readers),
            new Endpoint(HttpMethod.POST, b + "/visits/" + any + "/invoice", writers),
        };
    }

    private int call(Endpoint e, String auth) throws Exception {
        var req = request(e.method(), e.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
        if (auth != null) {
            req.header(HttpHeaders.AUTHORIZATION, auth);
        }
        return mvc.perform(req).andReturn().getResponse().getStatus();
    }

    @Test
    void everyEndpointIsOpenToExactlyTheIntendedRoles() throws Exception {
        for (Endpoint e : endpoints()) {
            for (var role : tokenByRole.entrySet()) {
                int status = call(e, role.getValue());
                assertThat(status == 403 || status == 401)
                        .as("%s %s as %s answered %d", e.method(), e.path(), role.getKey(), status)
                        .isEqualTo(!e.allowed().contains(role.getKey()));
            }
        }
    }

    @Test
    void nobodyGetsInWithoutSigningIn() throws Exception {
        for (Endpoint e : endpoints()) {
            assertThat(call(e, null)).as("%s %s without a token", e.method(), e.path()).isEqualTo(401);
        }
    }
}
