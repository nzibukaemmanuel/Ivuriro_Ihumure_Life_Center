package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PatientApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;

    private String desk;

    @BeforeEach
    void signInReceptionist() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll(); // audit rows stay: the table is append-only
    }

    private static String body(String first, String phone, String nin) {
        return body(first, phone, nin, null);
    }

    private static String body(String first, String phone, String nin, Long version) {
        return "{" + (version == null ? "" : "\"version\":" + version + ",")
                + "\"firstName\":\"" + first + "\",\"lastName\":\"Akello\",\"sex\":\"FEMALE\","
                + "\"dateOfBirth\":\"1990-05-17\",\"phone\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"nationalId\":" + (nin == null ? "null" : "\"" + nin + "\"") + ",\"district\":\"Kampala\",\"confirmNotDuplicate\":true}";
    }

    private ResultActions register(String auth, String json) throws Exception {
        return mvc.perform(post("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions update(String auth, String id, String json) throws Exception {
        return mvc.perform(put("/api/v1/patients/" + id).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String auditFor(String entityId) throws Exception {
        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        String admin = bearer(mvc, "auditor@clinic.test", PASSWORD);
        return mvc.perform(get("/api/v1/audit-logs").param("entityId", entityId).param("sort", "occurredAt,asc")
                .header(HttpHeaders.AUTHORIZATION, admin)).andReturn().getResponse().getContentAsString();
    }

    // ---- who may register ----

    @Test
    void anonymousAndUnauthorisedRolesAreRefused() throws Exception {
        mvc.perform(post("/api/v1/patients").contentType(MediaType.APPLICATION_JSON).content(body("Grace", null, null)))
                .andExpect(status().isUnauthorized());
        activeUser(userService, "pharm@clinic.test", "PHARMACIST");
        register(bearer(mvc, "pharm@clinic.test", PASSWORD), body("Grace", null, null)).andExpect(status().isForbidden());
        update(bearer(mvc, "pharm@clinic.test", PASSWORD), "00000000-0000-0000-0000-000000000001",
                body("Grace", null, null, 0L)).andExpect(status().isForbidden());
    }

    @Test
    void administratorReceptionistNurseAndDoctorMayRegister() throws Exception {
        for (String role : List.of("ADMINISTRATOR", "RECEPTIONIST", "NURSE", "DOCTOR")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            register(bearer(mvc, email, PASSWORD), body("Grace" + role.charAt(0), null, null))
                    .andExpect(status().isCreated());
        }
    }

    // ---- registering ----

    @Test
    void registersAPatientWithNumberNormalisedPhoneAndAge() throws Exception {
        register(desk, body("  Grace ", "0700 123 456", "cm12345678abcd"))
                .andExpect(status().isCreated())
                .andExpect(header().exists(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.patientNumber").value(org.hamcrest.Matchers.matchesPattern("IIL-\\d{6}")))
                .andExpect(jsonPath("$.firstName").value("Grace"))
                .andExpect(jsonPath("$.phone").value("+256700123456"))
                .andExpect(jsonPath("$.nationalId").value("CM12345678ABCD"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.ageYears").isNumber())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void validationErrorsNameEveryBadField() throws Exception {
        register(desk, "{\"firstName\":\"\",\"lastName\":\"Akello\",\"sex\":\"FEMALE\",\"dateOfBirth\":\"2999-01-01\","
                + "\"phone\":\"123\",\"nationalId\":\"SHORT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[?(@.field=='firstName')]").isNotEmpty());

        register(desk, "{\"firstName\":\"Grace\",\"lastName\":\"Akello\",\"sex\":\"FEMALE\",\"dateOfBirth\":\"2999-01-01\","
                + "\"phone\":\"123\",\"nationalId\":\"SHORT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[?(@.field=='dateOfBirth')]").isNotEmpty())
                .andExpect(jsonPath("$.violations[?(@.field=='phone')]").isNotEmpty())
                .andExpect(jsonPath("$.violations[?(@.field=='nationalId')]").isNotEmpty());
    }

    @Test
    void missingRequiredFieldsAndBadEnumsAreRejected() throws Exception {
        register(desk, "{}").andExpect(status().isBadRequest());
        register(desk, "{\"firstName\":\"G\",\"lastName\":\"A\",\"sex\":\"ROBOT\",\"dateOfBirth\":\"1990-01-01\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        register(desk, "{\"firstName\":\"G\",\"lastName\":\"A\",\"sex\":\"FEMALE\",\"dateOfBirth\":\"not-a-date\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAlreadyRegisteredNationalIdIsRefused() throws Exception {
        register(desk, body("Grace", null, "CM12345678ABCD")).andExpect(status().isCreated());
        register(desk, body("Someone", null, "cm12345678abcd")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NATIONAL_ID"));
    }

    // ---- updating ----

    @Test
    void updateChangesDetailsBumpsTheVersionAndRecordsOnlyFieldNames() throws Exception {
        String created = register(desk, body("Grace", "0700123456", null)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        update(desk, id, body("Gracia", "0711 222 333", null, 0L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Gracia"))
                .andExpect(jsonPath("$.phone").value("+256711222333"))
                .andExpect(jsonPath("$.version").value(1));

        String audit = auditFor(id);
        assertThat(audit).contains("PATIENT_REGISTERED", "PATIENT_UPDATED", "firstName,phone");
        assertThat(audit).doesNotContain("Grace", "Gracia", "0711", "256711", "Akello");
    }

    @Test
    void anUpdateThatChangesNothingIsNotAudited() throws Exception {
        String created = register(desk, body("Grace", "0700123456", null)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        update(desk, id, body("Grace", "+256700123456", null, 0L)).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));

        assertThat(auditFor(id)).doesNotContain("PATIENT_UPDATED");
    }

    @Test
    void aStaleVersionIsRefusedSoNobodyOverwritesAColleague() throws Exception {
        String created = register(desk, body("Grace", null, null)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        update(desk, id, body("First", null, null, 0L)).andExpect(status().isOk());

        update(desk, id, body("Second", null, null, 0L)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
    }

    @Test
    void updatingToAnotherPatientsNationalIdIsRefusedButKeepingYourOwnIsFine() throws Exception {
        register(desk, body("Grace", null, "CM12345678ABCD")).andExpect(status().isCreated());
        String other = register(desk, body("Peter", null, "CM99999999ZZZZ")).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(other, "$.id");

        update(desk, id, body("Peter", null, "CM12345678ABCD", 0L)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_NATIONAL_ID"));
        update(desk, id, body("Petra", null, "CM99999999ZZZZ", 0L)).andExpect(status().isOk());
    }

    @Test
    void unknownPatientIsNotFoundAndMalformedIdIsABadRequest() throws Exception {
        update(desk, "00000000-0000-0000-0000-000000000001", body("Grace", null, null, 0L))
                .andExpect(status().isNotFound());
        update(desk, "nope", body("Grace", null, null, 0L)).andExpect(status().isBadRequest());
    }

    @Test
    void updateRequiresTheVersion() throws Exception {
        String created = register(desk, body("Grace", null, null)).andReturn().getResponse().getContentAsString();
        update(desk, JsonPath.read(created, "$.id"), body("Grace", null, null)).andExpect(status().isBadRequest());
    }

}
