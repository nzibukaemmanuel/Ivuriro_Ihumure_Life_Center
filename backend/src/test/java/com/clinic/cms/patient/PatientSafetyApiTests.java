package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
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
class PatientSafetyApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired PatientAllergyRepository allergies;
    @Autowired PatientAlertRepository alerts;

    private String nurse;
    private Patient patient;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        patient = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    @AfterEach
    void cleanUp() {
        alerts.deleteAll();
        allergies.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private String url(String tail) {
        return "/api/v1/patients/" + patient.getId() + tail;
    }

    private ResultActions send(boolean post, String auth, String url, String json) throws Exception {
        var req = (post ? post(url) : put(url)).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(req);
    }

    private String addAllergy(String substance, String severity) throws Exception {
        return send(true, nurse, url("/allergies"),
                "{\"substance\":\"" + substance + "\",\"reaction\":\"Rash\",\"severity\":\"" + severity + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private String audit() throws Exception {
        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        return mvc.perform(get("/api/v1/audit-logs").param("size", "100").header(HttpHeaders.AUTHORIZATION,
                bearer(mvc, "auditor@clinic.test", PASSWORD))).andReturn().getResponse().getContentAsString();
    }

    // ---- who may do what ----

    @Test
    void cliniciansWriteEveryoneWithPatientReadMayReadAndOthersAreRefused() throws Exception {
        mvc.perform(get(url("/allergies"))).andExpect(status().isUnauthorized());
        String allergyJson = "{\"substance\":\"Penicillin\",\"severity\":\"SEVERE\"}";

        for (String role : List.of("RECEPTIONIST", "ADMINISTRATOR")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            String auth = bearer(mvc, email, PASSWORD);
            mvc.perform(get(url("/allergies")).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk());
            mvc.perform(get(url("/alerts")).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk());
            send(true, auth, url("/allergies"), allergyJson).andExpect(status().isForbidden());
            send(true, auth, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\"x\"}").andExpect(status().isForbidden());
        }

        activeUser(userService, "doctor@clinic.test", "DOCTOR");
        send(true, bearer(mvc, "doctor@clinic.test", PASSWORD), url("/allergies"), allergyJson)
                .andExpect(status().isCreated());
    }

    // ---- allergies ----

    @Test
    void addsAndListsAllergiesMostUrgentFirst() throws Exception {
        addAllergy("Dust", "MILD");
        String peanuts = addAllergy("Peanuts", "LIFE_THREATENING");
        addAllergy("Penicillin", "SEVERE");
        // Resolve peanuts: it must drop below the active ones.
        send(false, nurse, url("/allergies/" + JsonPath.read(peanuts, "$.id")),
                "{\"version\":0,\"severity\":\"LIFE_THREATENING\",\"status\":\"RESOLVED\"}").andExpect(status().isOk());

        mvc.perform(get(url("/allergies")).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].substance").value("Penicillin"))
                .andExpect(jsonPath("$[1].substance").value("Dust"))
                .andExpect(jsonPath("$[2].substance").value("Peanuts"))
                .andExpect(jsonPath("$[2].status").value("RESOLVED"));
    }

    @Test
    void validationAndDuplicateRules() throws Exception {
        send(true, nurse, url("/allergies"), "{\"substance\":\" \",\"severity\":\"MILD\"}").andExpect(status().isBadRequest());
        send(true, nurse, url("/allergies"), "{\"substance\":\"X\"}").andExpect(status().isBadRequest());
        send(true, nurse, url("/allergies"), "{\"substance\":\"X\",\"severity\":\"HUGE\"}").andExpect(status().isBadRequest());
        send(true, nurse, url("/allergies"), "{\"substance\":\"X\",\"severity\":\"MILD\",\"notedOn\":\"2999-01-01\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("notedOn"));

        addAllergy("Penicillin", "SEVERE");
        send(true, nurse, url("/allergies"), "{\"substance\":\" penicillin \",\"severity\":\"MILD\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ALLERGY"));
    }

    @Test
    void anAllergyEnteredInErrorIsFinalButAResolvedOneCanComeBack() throws Exception {
        String id = JsonPath.read(addAllergy("Penicillin", "SEVERE"), "$.id");
        String base = url("/allergies/" + id);

        send(false, nurse, base, "{\"version\":0,\"severity\":\"SEVERE\",\"status\":\"RESOLVED\"}").andExpect(status().isOk());
        send(false, nurse, base, "{\"version\":1,\"severity\":\"SEVERE\",\"status\":\"ACTIVE\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        send(false, nurse, base, "{\"version\":2,\"severity\":\"SEVERE\",\"status\":\"ENTERED_IN_ERROR\"}")
                .andExpect(status().isOk());
        send(false, nurse, base, "{\"version\":3,\"severity\":\"SEVERE\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALLERGY_ENTERED_IN_ERROR"));
    }

    @Test
    void anAllergyCannotBeReactivatedWhileAnotherActiveOneHasTheSameSubstance() throws Exception {
        String old = JsonPath.read(addAllergy("Penicillin", "SEVERE"), "$.id");
        send(false, nurse, url("/allergies/" + old), "{\"version\":0,\"severity\":\"SEVERE\",\"status\":\"RESOLVED\"}")
                .andExpect(status().isOk());
        addAllergy("Penicillin", "MILD");

        send(false, nurse, url("/allergies/" + old), "{\"version\":1,\"severity\":\"SEVERE\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_ALLERGY"));
    }

    @Test
    void staleVersionsUnknownIdsAndOtherPatientsAllergiesAreRefused() throws Exception {
        String id = JsonPath.read(addAllergy("Penicillin", "SEVERE"), "$.id");
        send(false, nurse, url("/allergies/" + id), "{\"version\":0,\"severity\":\"MILD\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isOk());
        send(false, nurse, url("/allergies/" + id), "{\"version\":0,\"severity\":\"MILD\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
        send(false, nurse, url("/allergies/00000000-0000-0000-0000-000000000001"),
                "{\"version\":0,\"severity\":\"MILD\",\"status\":\"ACTIVE\"}").andExpect(status().isNotFound());

        Patient other = patients.saveAndFlush(new Patient(new PatientDetails("Peter", "Mugisha", null, Sex.MALE,
                LocalDate.of(1985, 1, 2), false, null, null, null, null, null, null, null, null, null, null), null));
        send(false, nurse, "/api/v1/patients/" + other.getId() + "/allergies/" + id,
                "{\"version\":1,\"severity\":\"MILD\",\"status\":\"RESOLVED\"}").andExpect(status().isNotFound());
    }

    @Test
    void unknownPatientIs404() throws Exception {
        mvc.perform(get("/api/v1/patients/00000000-0000-0000-0000-000000000001/allergies")
                .header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isNotFound());
        send(true, nurse, "/api/v1/patients/00000000-0000-0000-0000-000000000001/allergies",
                "{\"substance\":\"X\",\"severity\":\"MILD\"}").andExpect(status().isNotFound());
    }

    @Test
    void archivedPatientsCannotBeChangedButCanBeRead() throws Exception {
        String id = JsonPath.read(addAllergy("Penicillin", "SEVERE"), "$.id");
        patient.archive(null);
        patients.saveAndFlush(patient);

        mvc.perform(get(url("/allergies")).header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isOk());
        send(true, nurse, url("/allergies"), "{\"substance\":\"Dust\",\"severity\":\"MILD\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_ARCHIVED"));
        send(false, nurse, url("/allergies/" + id), "{\"version\":0,\"severity\":\"MILD\",\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict());
        send(true, nurse, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\"x\"}").andExpect(status().isConflict());
    }

    // ---- alerts ----

    @Test
    void alertsCanBeAddedSwitchedOffAndAreListedActiveFirst() throws Exception {
        String first = send(true, nurse, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\" Fall risk \"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.message").value("Fall risk"))
                .andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString();
        send(true, nurse, url("/alerts"), "{\"category\":\"ADMINISTRATIVE\",\"message\":\"Needs interpreter\"}")
                .andExpect(status().isCreated());

        send(false, nurse, url("/alerts/" + JsonPath.read(first, "$.id")),
                "{\"version\":0,\"message\":\"Fall risk\",\"active\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.version").value(1));

        mvc.perform(get(url("/alerts")).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(jsonPath("$[0].message").value("Needs interpreter"))
                .andExpect(jsonPath("$[1].active").value(false));
    }

    @Test
    void alertValidationVersionsAndOwnership() throws Exception {
        send(true, nurse, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\"\"}").andExpect(status().isBadRequest());
        send(true, nurse, url("/alerts"), "{\"category\":\"NOPE\",\"message\":\"x\"}").andExpect(status().isBadRequest());
        send(true, nurse, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\"" + "x".repeat(301) + "\"}")
                .andExpect(status().isBadRequest());

        String id = JsonPath.read(send(true, nurse, url("/alerts"), "{\"category\":\"CLINICAL\",\"message\":\"Diabetic\"}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(false, nurse, url("/alerts/" + id), "{\"version\":5,\"message\":\"Diabetic\",\"active\":true}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
        send(false, nurse, url("/alerts/" + id), "{\"version\":0,\"message\":\"Diabetic\"}").andExpect(status().isBadRequest());
        send(false, nurse, url("/alerts/00000000-0000-0000-0000-000000000001"),
                "{\"version\":0,\"message\":\"x\",\"active\":true}").andExpect(status().isNotFound());
    }

    // ---- audit ----

    @Test
    void changesAreAuditedWithIdsAndStatusButNoClinicalText() throws Exception {
        String id = JsonPath.read(addAllergy("Penicillin", "SEVERE"), "$.id");
        send(false, nurse, url("/allergies/" + id), "{\"version\":0,\"severity\":\"SEVERE\",\"status\":\"RESOLVED\"}")
                .andExpect(status().isOk());
        send(true, nurse, url("/alerts"), "{\"category\":\"SAFETY\",\"message\":\"Fall risk\"}").andExpect(status().isCreated());

        String log = audit();
        assertThat(log).contains("ALLERGY_ADDED", "ALLERGY_UPDATED", "RESOLVED", "ALERT_ADDED", patient.getId().toString());
        assertThat(log).doesNotContain("Penicillin", "Fall risk", "Rash");
    }
}
