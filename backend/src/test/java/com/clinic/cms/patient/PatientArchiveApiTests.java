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
class PatientArchiveApiTests {

    private static final String REASON = "Duplicate of IIL-000012";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired PatientAllergyRepository allergies;
    @Autowired PatientAlertRepository alerts;

    private String admin;
    private String adminId;
    private Patient patient;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        adminId = JsonPath.read(mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString(), "$.id");
        patient = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, "CM12345678ABCD", null, null, null, null, null, null),
                null));
    }

    @AfterEach
    void cleanUp() {
        alerts.deleteAll();
        allergies.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions archive(String auth, String json) throws Exception {
        return mvc.perform(post("/api/v1/patients/" + patient.getId() + "/archive")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions restore(String auth) throws Exception {
        return mvc.perform(post("/api/v1/patients/" + patient.getId() + "/restore").header(HttpHeaders.AUTHORIZATION, auth));
    }

    private ResultActions archiveWithReason() throws Exception {
        return archive(admin, "{\"reason\":\"" + REASON + "\"}");
    }

    // ---- who may ----

    @Test
    void onlyAdministratorsMayArchiveOrRestore() throws Exception {
        mvc.perform(post("/api/v1/patients/" + patient.getId() + "/archive").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"x\"}")).andExpect(status().isUnauthorized());
        for (String role : List.of("RECEPTIONIST", "NURSE", "DOCTOR")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            String auth = bearer(mvc, email, PASSWORD);
            archive(auth, "{\"reason\":\"x\"}").andExpect(status().isForbidden());
            restore(auth).andExpect(status().isForbidden());
        }
        archiveWithReason().andExpect(status().isOk());
    }

    // ---- archiving ----

    @Test
    void archivingNeedsAReasonAndStoresIt() throws Exception {
        archive(admin, "{}").andExpect(status().isBadRequest());
        archive(admin, "{\"reason\":\"   \"}").andExpect(status().isBadRequest());
        archive(admin, "{\"reason\":\"" + "x".repeat(301) + "\"}").andExpect(status().isBadRequest());

        archiveWithReason().andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.archiveReason").value(REASON))
                .andExpect(jsonPath("$.archivedAt").isNotEmpty());
    }

    @Test
    void anArchivedPatientLeavesEverydayListsButCanStillBeFoundAndOpened() throws Exception {
        archiveWithReason().andExpect(status().isOk());

        mvc.perform(get("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/v1/patients").param("status", "ARCHIVED").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/patients/" + patient.getId()).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.archiveReason").value(REASON));
    }

    @Test
    void archivingTwiceOrRestoringAnActivePatientIsRefused() throws Exception {
        restore(admin).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_NOT_ARCHIVED"));
        archiveWithReason().andExpect(status().isOk());
        archiveWithReason().andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ALREADY_ARCHIVED"));
    }

    @Test
    void anArchivedRecordIsFrozenUntilRestored() throws Exception {
        archiveWithReason().andExpect(status().isOk());
        mvc.perform(put("/api/v1/patients/" + patient.getId()).header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1,\"firstName\":\"G\",\"lastName\":\"A\",\"sex\":\"FEMALE\",\"dateOfBirth\":\"1990-05-17\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_ARCHIVED")); // the administrator may edit, but not an archived record; nor may a clinician:
        activeUser(userService, "nurse@clinic.test", "NURSE");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        mvc.perform(put("/api/v1/patients/" + patient.getId()).header(HttpHeaders.AUTHORIZATION, nurse)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1,\"firstName\":\"G\",\"lastName\":\"A\",\"sex\":\"FEMALE\",\"dateOfBirth\":\"1990-05-17\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_ARCHIVED"));
    }

    // ---- restoring ----

    @Test
    void restoringBringsTheRecordBackWithItsClinicalDataIntact() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        mvc.perform(post("/api/v1/patients/" + patient.getId() + "/allergies").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"substance\":\"Penicillin\",\"severity\":\"SEVERE\"}"))
                .andExpect(status().isCreated());

        archiveWithReason().andExpect(status().isOk());
        restore(admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.archivedAt").doesNotExist())
                .andExpect(jsonPath("$.archiveReason").doesNotExist());

        mvc.perform(get("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/patients/" + patient.getId() + "/allergies").header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(jsonPath("$[0].substance").value("Penicillin"));
    }

    @Test
    void aRestoredPatientCanBeEditedAgain() throws Exception {
        archiveWithReason().andExpect(status().isOk());
        restore(admin).andExpect(status().isOk());
        long version = patients.findById(patient.getId()).orElseThrow().getVersion();

        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        mvc.perform(put("/api/v1/patients/" + patient.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(mvc, "desk@clinic.test", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + ",\"firstName\":\"Gracia\",\"lastName\":\"Akello\","
                                + "\"sex\":\"FEMALE\",\"dateOfBirth\":\"1990-05-17\",\"nationalId\":\"CM12345678ABCD\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.firstName").value("Gracia"));
    }

    @Test
    void anArchivedPatientsNationalIdStillCannotBeReused() throws Exception {
        archiveWithReason().andExpect(status().isOk());
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        mvc.perform(post("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, bearer(mvc, "desk@clinic.test", PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Other\",\"lastName\":\"Person\",\"sex\":\"MALE\",\"dateOfBirth\":\"1980-01-01\","
                                + "\"nationalId\":\"CM12345678ABCD\",\"confirmNotDuplicate\":true}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_NATIONAL_ID"));
    }

    @Test
    void unknownPatientIs404() throws Exception {
        mvc.perform(post("/api/v1/patients/00000000-0000-0000-0000-000000000001/archive")
                        .header(HttpHeaders.AUTHORIZATION, admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/patients/00000000-0000-0000-0000-000000000001/restore")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound());
    }

    // ---- audit ----

    @Test
    void bothActionsAreAuditedWithTheAdministratorButWithoutTheReasonText() throws Exception {
        archiveWithReason().andExpect(status().isOk());
        restore(admin).andExpect(status().isOk());

        String log = mvc.perform(get("/api/v1/audit-logs").param("entityId", patient.getId().toString())
                        .param("sort", "occurredAt,asc").header(HttpHeaders.AUTHORIZATION, admin))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(log, "$.content[?(@.action=='PATIENT_ARCHIVED' || @.action=='PATIENT_RESTORED')].action"))
                .containsExactly("PATIENT_ARCHIVED", "PATIENT_RESTORED");
        assertThat(JsonPath.<List<String>>read(log, "$.content[?(@.action=='PATIENT_ARCHIVED')].actorId"))
                .containsExactly(adminId);
        assertThat(log).doesNotContain("Duplicate of", "IIL-000012");
    }
}
