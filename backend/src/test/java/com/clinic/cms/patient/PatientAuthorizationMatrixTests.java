package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientAlertRepository;
import com.clinic.cms.patient.infrastructure.PatientAllergyRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.LocalDate;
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

/**
 * One table that says, for every patient endpoint, which roles may call it. A role is "allowed" when the
 * server does not answer 401/403; whether the request itself is then valid is covered by the feature tests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PatientAuthorizationMatrixTests {

    private static final String ADMIN = "ADMINISTRATOR";
    private static final String RECEPTION = "RECEPTIONIST";
    private static final String NURSE = "NURSE";
    private static final String DOCTOR = "DOCTOR";

    private record Endpoint(HttpMethod method, String path, Set<String> allowed) {}

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired PatientAllergyRepository allergies;
    @Autowired PatientAlertRepository alerts;

    private final Map<String, String> tokensByRole = new LinkedHashMap<>();
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        for (String role : new String[] {ADMIN, RECEPTION, NURSE, DOCTOR}) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            tokensByRole.put(role, bearer(mvc, email, PASSWORD));
        }
        Patient p = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
        base = "/api/v1/patients/" + p.getId();
    }

    @AfterEach
    void cleanUp() {
        alerts.deleteAll();
        allergies.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Endpoint[] endpoints() {
        String any = "00000000-0000-0000-0000-000000000000";
        return new Endpoint[] {
            new Endpoint(HttpMethod.GET, "/api/v1/patients", Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.POST, "/api/v1/patients", Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.GET, base, Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.PUT, base, Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.POST, base + "/archive", Set.of(ADMIN)),
            new Endpoint(HttpMethod.POST, base + "/restore", Set.of(ADMIN)),
            new Endpoint(HttpMethod.GET, base + "/allergies", Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.POST, base + "/allergies", Set.of(NURSE, DOCTOR)),
            new Endpoint(HttpMethod.PUT, base + "/allergies/" + any, Set.of(NURSE, DOCTOR)),
            new Endpoint(HttpMethod.GET, base + "/alerts", Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.POST, base + "/alerts", Set.of(NURSE, DOCTOR)),
            new Endpoint(HttpMethod.PUT, base + "/alerts/" + any, Set.of(NURSE, DOCTOR)),
            new Endpoint(HttpMethod.GET, base + "/consents", Set.of(ADMIN, RECEPTION, NURSE, DOCTOR)),
            new Endpoint(HttpMethod.POST, base + "/consents", Set.of(RECEPTION, NURSE)),
        };
    }

    private int call(Endpoint e, String auth) throws Exception {
        var req = request(e.method(), e.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
        if (auth != null) req.header(HttpHeaders.AUTHORIZATION, auth);
        return mvc.perform(req).andReturn().getResponse().getStatus();
    }

    @Test
    void every_patient_endpoint_is_open_to_exactly_the_intended_roles() throws Exception {
        for (Endpoint e : endpoints()) {
            for (var role : tokensByRole.entrySet()) {
                int status = call(e, role.getValue());
                boolean denied = status == 403 || status == 401;
                assertThat(denied)
                        .as("%s %s as %s answered %d", e.method(), e.path(), role.getKey(), status)
                        .isEqualTo(!e.allowed().contains(role.getKey()));
            }
        }
    }

    @Test
    void nobody_can_use_a_patient_endpoint_without_signing_in() throws Exception {
        for (Endpoint e : endpoints()) {
            assertThat(call(e, null)).as("%s %s without a token", e.method(), e.path()).isEqualTo(401);
        }
    }
}
