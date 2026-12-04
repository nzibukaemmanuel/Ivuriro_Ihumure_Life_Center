package com.clinic.cms.laboratory;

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

/** Every laboratory endpoint and exactly which roles may call it. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LabAuthorizationMatrixTests {

    private static final String[] ROLES = {"ADMINISTRATOR", "RECEPTIONIST", "NURSE", "DOCTOR", "ACCOUNTANT", "LAB_TECHNICIAN", "PHARMACIST"};

    private record Endpoint(HttpMethod method, String path, Set<String> allowed) { }

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    private final Map<String, String> tokenByRole = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        for (String role : ROLES) {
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
        Set<String> readers = Set.of("NURSE", "DOCTOR", "LAB_TECHNICIAN");
        return new Endpoint[] {
            new Endpoint(HttpMethod.GET, "/api/v1/lab/tests", readers),
            new Endpoint(HttpMethod.GET, "/api/v1/lab/orders", readers),
            new Endpoint(HttpMethod.GET, "/api/v1/visits/" + any + "/lab-orders", readers),
            new Endpoint(HttpMethod.POST, "/api/v1/visits/" + any + "/lab-orders", Set.of("DOCTOR")),
            new Endpoint(HttpMethod.POST, "/api/v1/lab/orders/" + any + "/collect", Set.of("NURSE", "LAB_TECHNICIAN")),
            new Endpoint(HttpMethod.POST, "/api/v1/lab/orders/" + any + "/result", Set.of("LAB_TECHNICIAN")),
            new Endpoint(HttpMethod.POST, "/api/v1/lab/orders/" + any + "/verify", Set.of("LAB_TECHNICIAN")),
            new Endpoint(HttpMethod.POST, "/api/v1/lab/orders/" + any + "/cancel", Set.of("DOCTOR")),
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
