package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PatientConsentApiTests {

    private static final String CROSS = "CROSS_BORDER_STORAGE";
    private static final String DATA = "DATA_PROCESSING";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired JdbcClient jdbc;

    private String desk;
    private Patient adult;
    private Patient child;

    private Patient save(String first, LocalDate dob) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, "Akello", null, Sex.FEMALE, dob, false,
                null, null, null, null, null, null, null, null, null, null), null));
    }

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        adult = save("Grace", LocalDate.of(1990, 5, 17));
        child = save("Moses", LocalDate.now().minusYears(5));
    }

    @AfterEach
    void cleanUp() {
        // The table is append-only in production. Tests switch the guard off just long enough to clean up.
        jdbc.sql("alter table patient_consents disable trigger user").update();
        jdbc.sql("delete from patient_consents").update();
        jdbc.sql("alter table patient_consents enable trigger user").update();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions record(String auth, Patient p, String type, boolean granted, String givenBy, String note)
            throws Exception {
        String json = "{\"consentType\":\"" + type + "\",\"granted\":" + granted + ",\"givenBy\":\"" + givenBy + "\""
                + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}";
        return mvc.perform(post("/api/v1/patients/" + p.getId() + "/consents").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions read(Patient p) throws Exception {
        return mvc.perform(get("/api/v1/patients/" + p.getId() + "/consents").header(HttpHeaders.AUTHORIZATION, desk));
    }

    // ---- access ----

    @Test
    void frontDeskAndNursesRecordWhileDoctorsAndAdministratorsOnlyRead() throws Exception {
        mvc.perform(get("/api/v1/patients/" + adult.getId() + "/consents")).andExpect(status().isUnauthorized());
        for (String role : List.of("DOCTOR", "ADMINISTRATOR")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            String auth = bearer(mvc, email, PASSWORD);
            mvc.perform(get("/api/v1/patients/" + adult.getId() + "/consents").header(HttpHeaders.AUTHORIZATION, auth))
                    .andExpect(status().isOk());
            record(auth, adult, DATA, true, "PATIENT", null).andExpect(status().isForbidden());
        }
        activeUser(userService, "nurse@clinic.test", "NURSE");
        record(bearer(mvc, "nurse@clinic.test", PASSWORD), adult, DATA, true, "PATIENT", null).andExpect(status().isCreated());
        record(desk, adult, CROSS, true, "PATIENT", null).andExpect(status().isCreated());
    }

    // ---- the story of one patient ----

    @Test
    void startsAsNotRecordedForBothTypes() throws Exception {
        read(adult).andExpect(status().isOk())
                .andExpect(jsonPath("$.current.length()").value(2))
                .andExpect(jsonPath("$.current[?(@.consentType=='DATA_PROCESSING')].status").value("NOT_RECORDED"))
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("NOT_RECORDED"))
                .andExpect(jsonPath("$.history.length()").value(0));
    }

    @Test
    void grantWithdrawAndGrantAgainKeepsTheWholeHistory() throws Exception {
        record(desk, adult, CROSS, true, "PATIENT", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("GRANTED"));
        record(desk, adult, CROSS, false, "PATIENT", "Changed her mind")
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("WITHDRAWN"));
        record(desk, adult, CROSS, true, "PATIENT", null)
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("GRANTED"));

        read(adult).andExpect(jsonPath("$.history.length()").value(3))
                .andExpect(jsonPath("$.history[0].granted").value(true))
                .andExpect(jsonPath("$.history[1].granted").value(false))
                .andExpect(jsonPath("$.history[1].note").value("Changed her mind"))
                .andExpect(jsonPath("$.history[2].granted").value(true))
                .andExpect(jsonPath("$.history[0].recordedBy").isNotEmpty())
                .andExpect(jsonPath("$.history[0].recordedAt").isNotEmpty());
    }

    @Test
    void refusingFromTheStartIsDeclinedNotWithdrawn() throws Exception {
        record(desk, adult, DATA, false, "PATIENT", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.current[?(@.consentType=='DATA_PROCESSING')].status").value("DECLINED"));
    }

    @Test
    void theTwoTypesAreIndependent() throws Exception {
        record(desk, adult, DATA, true, "PATIENT", null);
        read(adult).andExpect(jsonPath("$.current[?(@.consentType=='DATA_PROCESSING')].status").value("GRANTED"))
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("NOT_RECORDED"));
    }

    @Test
    void repeatingTheCurrentDecisionIsRefusedButAChangeOfGiverIsAllowed() throws Exception {
        record(desk, adult, DATA, true, "PATIENT", null).andExpect(status().isCreated());
        record(desk, adult, DATA, true, "PATIENT", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT_UNCHANGED"));
        record(desk, adult, DATA, true, "REPRESENTATIVE", "Sister, Jane Akello").andExpect(status().isCreated());
    }

    // ---- who may consent ----

    @Test
    void someoneElseGivingConsentMustBeNamed() throws Exception {
        record(desk, adult, DATA, true, "GUARDIAN", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("note"));
        record(desk, adult, DATA, true, "REPRESENTATIVE", "  ").andExpect(status().isBadRequest());
        record(desk, adult, DATA, true, "GUARDIAN", "Court-appointed guardian, J. Okello").andExpect(status().isCreated());
    }

    @Test
    void aChildCannotConsentForThemselvesButAParentCan() throws Exception {
        record(desk, child, DATA, true, "PATIENT", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("givenBy"));
        record(desk, child, DATA, true, "GUARDIAN", "Mother, Mary Akello").andExpect(status().isCreated());
    }

    @Test
    void aPatientWhoTurnsEighteenTodayMayConsentThemselves() throws Exception {
        Patient justAdult = save("Zed", LocalDate.now().minusYears(18));
        record(desk, justAdult, DATA, true, "PATIENT", null).andExpect(status().isCreated());
        Patient almost = save("Yan", LocalDate.now().minusYears(18).plusDays(1));
        record(desk, almost, DATA, true, "PATIENT", null).andExpect(status().isBadRequest());
    }

    // ---- input and edge cases ----

    @Test
    void badInputIsRejected() throws Exception {
        String url = "/api/v1/patients/" + adult.getId() + "/consents";
        for (String json : List.of("{}", "{\"consentType\":\"DATA_PROCESSING\",\"givenBy\":\"PATIENT\"}",
                "{\"consentType\":\"NOPE\",\"granted\":true,\"givenBy\":\"PATIENT\"}",
                "{\"consentType\":\"DATA_PROCESSING\",\"granted\":true,\"givenBy\":\"PATIENT\",\"note\":\""
                        + "x".repeat(301) + "\"}")) {
            mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, desk).contentType(MediaType.APPLICATION_JSON)
                    .content(json)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void unknownPatientIs404() throws Exception {
        mvc.perform(get("/api/v1/patients/00000000-0000-0000-0000-000000000001/consents")
                .header(HttpHeaders.AUTHORIZATION, desk)).andExpect(status().isNotFound());
    }

    @Test
    void consentCanBeWithdrawnEvenAfterThePatientIsArchived() throws Exception {
        record(desk, adult, CROSS, true, "PATIENT", null).andExpect(status().isCreated());
        adult.archive(null);
        patients.saveAndFlush(adult);

        record(desk, adult, CROSS, false, "PATIENT", "Withdrawn by phone").andExpect(status().isCreated())
                .andExpect(jsonPath("$.current[?(@.consentType=='CROSS_BORDER_STORAGE')].status").value("WITHDRAWN"));
    }

    @Test
    void thereIsNoWayToEditOrDeleteAConsentRecord() throws Exception {
        String url = "/api/v1/patients/" + adult.getId() + "/consents";
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, desk).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, desk)).andExpect(status().isMethodNotAllowed());
    }

    // ---- audit ----

    @Test
    void decisionsAreAuditedWithTypeAndOutcomeButNeverTheNote() throws Exception {
        record(desk, adult, CROSS, true, "GUARDIAN", "Mother, Mary Akello").andExpect(status().isCreated());
        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        String log = mvc.perform(get("/api/v1/audit-logs").param("entityId", adult.getId().toString())
                        .param("action", "CONSENT_RECORDED")
                        .header(HttpHeaders.AUTHORIZATION, bearer(mvc, "auditor@clinic.test", PASSWORD)))
                .andReturn().getResponse().getContentAsString();

        assertThat(com.jayway.jsonpath.JsonPath.<String>read(log, "$.content[0].details.type")).isEqualTo("CROSS_BORDER_STORAGE");
        assertThat(com.jayway.jsonpath.JsonPath.<String>read(log, "$.content[0].details.granted")).isEqualTo("true");
        assertThat(log).doesNotContain("Mary", "Mother");
    }
}
