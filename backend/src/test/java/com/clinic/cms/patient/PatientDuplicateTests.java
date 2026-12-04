package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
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

/** Duplicate detection when registering: warn on likely repeats, never on families who share a phone. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PatientDuplicateTests {

    private static final String PHONE = "0700123456";
    private static final String DOB = "1990-05-17";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;

    private String desk;

    @BeforeEach
    void signIn() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions register(String first, String last, String dob, String phone, boolean confirm) throws Exception {
        String json = "{\"firstName\":\"" + first + "\",\"lastName\":\"" + last + "\",\"sex\":\"FEMALE\","
                + "\"dateOfBirth\":\"" + dob + "\",\"phone\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"nationalId\":\"" + String.format("CM%08dWXYZ", System.nanoTime() % 100000000) + "\""
                + (confirm ? ",\"confirmNotDuplicate\":true" : "") + "}";
        return mvc.perform(post("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, desk)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String existing() throws Exception {
        return register("Grace", "Akello", DOB, PHONE, false).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void samePhoneAndSimilarNameIsHeldBackWithTheMatchesShown() throws Exception {
        String first = existing();
        long before = patients.count();

        register("Gracia", "Akelo", "1992-01-01", PHONE, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POSSIBLE_DUPLICATE"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].id").value((String) JsonPath.read(first, "$.id")))
                .andExpect(jsonPath("$.details[0].patientNumber").value((String) JsonPath.read(first, "$.patientNumber")))
                .andExpect(jsonPath("$.details[0].firstName").value("Grace"))
                .andExpect(jsonPath("$.details[0].reasons[0]").value("PHONE_AND_NAME"));

        assertThat(patients.count()).isEqualTo(before); // nothing was saved
    }

    @Test
    void theMatchShowsAMaskedPhoneAndNothingMoreSensitive() throws Exception {
        existing();
        String body = register("Grace", "Akello", "1992-01-01", PHONE, false).andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(body, "$.details[0].maskedPhone")).isEqualTo("+2567*****456");
        assertThat(body).doesNotContain("700123456").doesNotContain("nationalId").doesNotContain("CM");
    }

    @Test
    void familiesSharingAPhoneAreNotFlaggedWhenTheNamesDiffer() throws Exception {
        existing();
        register("Moses", "Okumu", "2015-03-02", PHONE, false).andExpect(status().isCreated());
    }

    @Test
    void sameBirthDateAndSimilarNameIsFlaggedEvenWithADifferentPhone() throws Exception {
        existing();
        register("Grace", "Akello", DOB, "0711222333", false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details[0].reasons[0]").value("BIRTHDATE_AND_NAME"));
    }

    @Test
    void sameBirthDateAloneIsNotEnough() throws Exception {
        existing();
        register("Peter", "Mugisha", DOB, "0711222333", false).andExpect(status().isCreated());
    }

    @Test
    void nameTypedInTheOtherOrderStillMatches() throws Exception {
        existing();
        register("Akello", "Grace", "1992-01-01", PHONE, false).andExpect(status().isConflict());
    }

    @Test
    void aDifferentPersonWithNothingInCommonIsRegisteredNormally() throws Exception {
        existing();
        register("Grace", "Akello", "1975-08-30", "0755000111", false).andExpect(status().isCreated());
    }

    @Test
    void aCoincidentalMatchOnBothPhoneAndBirthDateReportsBothReasons() throws Exception {
        existing();
        register("Grace", "Akello", DOB, PHONE, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.details[0].reasons.length()").value(2));
    }

    @Test
    void confirmingItIsSomeoneElseRegistersThemAndLeavesAnAccountableAuditEntry() throws Exception {
        existing();
        String created = register("Grace", "Akello", "1992-01-01", PHONE, true).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        String audit = mvc.perform(get("/api/v1/audit-logs").param("entityId", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(mvc, "auditor@clinic.test", PASSWORD)))
                .andReturn().getResponse().getContentAsString();
        assertThat(audit).contains("PATIENT_REGISTERED", "PATIENT_DUPLICATE_WARNING_OVERRIDDEN");
        assertThat(audit).doesNotContain("Grace", "Akello");
    }

    @Test
    void anArchivedPatientStillCountsAsAPossibleMatch() throws Exception {
        String first = existing();
        Patient p = patients.findById(java.util.UUID.fromString(JsonPath.read(first, "$.id"))).orElseThrow();
        p.archive(null);
        patients.saveAndFlush(p);

        register("Grace", "Akello", "1992-01-01", PHONE, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.details[0].status").value("ARCHIVED"));
    }

    @Test
    void withoutAPhoneOnlyTheBirthDateRuleApplies() throws Exception {
        existing();
        register("Grace", "Akello", "1992-01-01", null, false).andExpect(status().isCreated());
    }
}
