package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.util.LinkedHashMap;
import java.util.Map;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * One table for the whole appointments module: every endpoint, and exactly which roles may call it. "Allowed" means
 * the server does not answer 401 or 403; whether the request is then valid is covered by the feature tests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentAuthorizationMatrixTests {

    private static final String ADMIN = "ADMINISTRATOR";
    private static final String DESK = "RECEPTIONIST";
    private static final String NURSE = "NURSE";
    private static final String DOCTOR = "DOCTOR";
    private static final Set<String> EVERYONE = Set.of(ADMIN, DESK, NURSE, DOCTOR);

    private record Endpoint(HttpMethod method, String path, Set<String> allowed) { }

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired ProviderTimeOffRepository timeOff;

    private final Map<String, String> tokenByRole = new LinkedHashMap<>();
    private UUID doctorId;

    @BeforeEach
    void setUp() throws Exception {
        for (String role : new String[] {ADMIN, DESK, NURSE, DOCTOR}) {
            User u = activeUser(userService, role.toLowerCase() + "@clinic.test", role);
            tokenByRole.put(role, bearer(mvc, u.getEmail(), PASSWORD));
            if (role.equals(DOCTOR)) {
                doctorId = u.getId();
            }
        }
    }

    @AfterEach
    void cleanUp() {
        appointments.deleteAll();
        timeOff.deleteAll();
        hours.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Endpoint[] endpoints() {
        String any = "00000000-0000-0000-0000-000000000000";
        String p = "/api/v1/providers/" + doctorId;
        String a = "/api/v1/appointments";
        return new Endpoint[] {
            new Endpoint(HttpMethod.GET, "/api/v1/providers", EVERYONE),
            new Endpoint(HttpMethod.GET, p + "/schedule", EVERYONE),
            new Endpoint(HttpMethod.GET, p + "/availability?from=2030-01-07&to=2030-01-08", EVERYONE),
            new Endpoint(HttpMethod.PUT, p + "/working-hours", Set.of(ADMIN)),
            new Endpoint(HttpMethod.POST, p + "/time-off", Set.of(ADMIN)),
            new Endpoint(HttpMethod.DELETE, p + "/time-off/" + any, Set.of(ADMIN)),
            new Endpoint(HttpMethod.GET, a, EVERYONE),
            new Endpoint(HttpMethod.GET, a + "/" + any, EVERYONE),
            new Endpoint(HttpMethod.POST, a, Set.of(DESK, DOCTOR)),
            new Endpoint(HttpMethod.POST, a + "/" + any + "/reschedule", Set.of(DESK, DOCTOR)),
            new Endpoint(HttpMethod.POST, a + "/" + any + "/cancel", Set.of(DESK, DOCTOR)),
            new Endpoint(HttpMethod.POST, a + "/" + any + "/check-in", Set.of(DESK, NURSE)),
            new Endpoint(HttpMethod.POST, a + "/" + any + "/no-show", Set.of(DESK, NURSE)),
            new Endpoint(HttpMethod.POST, a + "/walk-in", Set.of(DESK, NURSE)),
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

    @Test
    void aStaffMemberWhoMustChangeTheirPasswordIsRefusedEverywhere() throws Exception {
        userService.createUser(new CreateUserCommand("fresh@clinic.test", "Fresh Hire", "temporary passphrase one",
                Set.of(DESK), null));
        String auth = bearer(mvc, "fresh@clinic.test", "temporary passphrase one");
        for (Endpoint e : endpoints()) {
            assertThat(call(e, auth)).as("%s %s before the password is changed", e.method(), e.path()).isEqualTo(403);
        }
    }

    @Test
    void aDeactivatedStaffMemberLosesAccessAtOnceNotWhenTheirTokenExpires() throws Exception {
        String auth = tokenByRole.get(DESK);
        Endpoint list = new Endpoint(HttpMethod.GET, "/api/v1/appointments", EVERYONE);
        assertThat(call(list, auth)).isEqualTo(200);

        User desk = users.findByEmail("receptionist@clinic.test").orElseThrow();
        desk.deactivate();
        users.saveAndFlush(desk);

        assertThat(call(list, auth)).as("the same token, after the account was deactivated").isEqualTo(401);
    }
}
