package com.clinic.cms.patient;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.CreateUserCommand;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PatientReadApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;

    private String nurse;
    private String nurseId;
    private Patient grace;
    private Patient peter;
    private Patient archived;

    private Patient save(String first, String last, String other, LocalDate dob, String phone, String nin, String district) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, other, Sex.FEMALE, dob, false,
                phone, null, "private@example.com", nin, district, null, null, null, null, null), null));
    }

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        nurseId = JsonPath.read(mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, nurse))
                .andReturn().getResponse().getContentAsString(), "$.id");
        grace = save("Grace", "Akello", "Mary", LocalDate.of(1990, 5, 17), "+256700123456", "CM12345678ABCD", "Gulu");
        peter = save("Peter", "Mugisha", null, LocalDate.of(1985, 1, 2), "+256755987654", null, "Mbarara");
        archived = save("Agnes", "Namutebi", null, LocalDate.of(1970, 3, 3), "+256772000111", null, "Kampala");
        archived.archive(null);
        patients.saveAndFlush(archived);
    }

    @AfterEach
    void cleanUp() {
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll(); // audit rows stay: the table is append-only
    }

    private ResultActions search(String... pairs) throws Exception {
        var req = get("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, nurse);
        for (int i = 0; i < pairs.length; i += 2) {
            req.param(pairs[i], pairs[i + 1]);
        }
        return mvc.perform(req);
    }

    private String audit(String... pairs) throws Exception {
        activeUser(userService, "auditor@clinic.test", "ADMINISTRATOR");
        var req = get("/api/v1/audit-logs").header(HttpHeaders.AUTHORIZATION, bearer(mvc, "auditor@clinic.test", PASSWORD));
        for (int i = 0; i < pairs.length; i += 2) {
            req.param(pairs[i], pairs[i + 1]);
        }
        return mvc.perform(req).andReturn().getResponse().getContentAsString();
    }

    // ---- access ----

    @Test
    void anonymousIsRefusedAndEveryClinicalRoleMayRead() throws Exception {
        mvc.perform(get("/api/v1/patients")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/patients/" + grace.getId())).andExpect(status().isUnauthorized());
        for (String role : List.of("RECEPTIONIST", "DOCTOR", "ADMINISTRATOR")) {
            String email = role.toLowerCase() + "@clinic.test";
            activeUser(userService, email, role);
            mvc.perform(get("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, bearer(mvc, email, PASSWORD)))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void anAccountStillOnItsTemporaryPasswordCannotReadPatients() throws Exception {
        userService.createUser(new CreateUserCommand("fresh@clinic.test", "Fresh", "temporary passphrase two",
                Set.of("NURSE"), null));
        String restricted = bearer(mvc, "fresh@clinic.test", "temporary passphrase two");
        mvc.perform(get("/api/v1/patients").header(HttpHeaders.AUTHORIZATION, restricted)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/patients/" + grace.getId()).header(HttpHeaders.AUTHORIZATION, restricted))
                .andExpect(status().isForbidden());
    }

    // ---- viewing one patient ----

    @Test
    void viewingAPatientReturnsTheFullRecordAndIsAudited() throws Exception {
        mvc.perform(get("/api/v1/patients/" + grace.getId()).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Grace"))
                .andExpect(jsonPath("$.nationalId").value("CM12345678ABCD"))
                .andExpect(jsonPath("$.email").value("private@example.com"))
                .andExpect(jsonPath("$.patientNumber").value(grace.getPatientNumber()));

        String log = audit("entityId", grace.getId().toString(), "action", "PATIENT_VIEWED");
        assertThat(JsonPath.<Integer>read(log, "$.totalElements")).isEqualTo(1);
        assertThat(JsonPath.<String>read(log, "$.content[0].actorId")).isEqualTo(nurseId);
        assertThat(log).doesNotContain("Grace", "Akello");
    }

    @Test
    void unknownPatientIs404AndBadIdIs400AndNeitherIsLoggedAsAView() throws Exception {
        mvc.perform(get("/api/v1/patients/00000000-0000-0000-0000-000000000001").header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/patients/nope").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isBadRequest());
        assertThat(JsonPath.<Integer>read(audit("entityId", "00000000-0000-0000-0000-000000000001"), "$.totalElements"))
                .isZero();
    }

    @Test
    void anArchivedPatientCanStillBeOpened() throws Exception {
        mvc.perform(get("/api/v1/patients/" + archived.getId()).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARCHIVED"));
    }

    // ---- searching ----

    @Test
    void listsActivePatientsOnlyByDefaultInNameOrder() throws Exception {
        search().andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].lastName").value("Akello"))
                .andExpect(jsonPath("$.content[0].registeredAt").isNotEmpty())
                .andExpect(jsonPath("$.content[1].lastName").value("Mugisha"));
    }

    @Test
    void archivedPatientsAppearOnlyWhenAskedFor() throws Exception {
        search("status", "ARCHIVED").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].lastName").value("Namutebi"));
        search("search", "Namutebi").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void findsByNamePartsInAnyCaseAndOrder() throws Exception {
        search("search", "gra").andExpect(jsonPath("$.totalElements").value(1));
        search("search", "AKELLO").andExpect(jsonPath("$.totalElements").value(1));
        search("search", "akello grace").andExpect(jsonPath("$.totalElements").value(1));
        search("search", "mary").andExpect(jsonPath("$.totalElements").value(1)); // other names
        search("search", "grace mugisha").andExpect(jsonPath("$.totalElements").value(0)); // every word must match
    }

    @Test
    void findsByPatientNumberAndNationalId() throws Exception {
        search("search", grace.getPatientNumber()).andExpect(jsonPath("$.content[0].id").value(grace.getId().toString()));
        search("search", "cm12345678abcd").andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void findsByPhoneHoweverItIsTyped() throws Exception {
        for (String typed : List.of("0700123456", "0700123", "+256700123456", "256700123", "700123")) {
            search("search", typed).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].lastName").value("Akello"));
        }
        search("search", "0799999999").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void searchTreatsWildcardsAndSqlAsPlainText() throws Exception {
        search("search", "%").andExpect(jsonPath("$.totalElements").value(0));
        search("search", "_").andExpect(jsonPath("$.totalElements").value(0));
        search("search", "x'; drop table patients; --").andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        search().andExpect(jsonPath("$.totalElements").value(2)); // table still there
    }

    @Test
    void summariesCarryNoNationalIdOrEmail() throws Exception {
        String body = search().andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("CM12345678ABCD", "private@example.com", "nationalId", "email");
    }

    // ---- paging and sorting ----

    @Test
    void pagesCapsSizeAndSortsOnlyByApprovedFields() throws Exception {
        search("size", "1", "page", "1").andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].lastName").value("Mugisha"));
        search("size", "5000").andExpect(jsonPath("$.size").value(100));
        search("sort", "dateOfBirth,asc").andExpect(jsonPath("$.content[0].lastName").value("Mugisha"));
        search("sort", "nationalId,asc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT"));
        search("sort", "email,asc").andExpect(status().isBadRequest());
    }

    @Test
    void peopleWithTheSameNameKeepAStableOrderAcrossPages() throws Exception {
        for (int i = 0; i < 5; i++) {
            save("Twin", "Same", null, LocalDate.of(2000, 1, 1 + i), null, null, null);
        }
        var seen = new java.util.HashSet<String>();
        for (int page = 0; page < 5; page++) {
            String body = search("search", "twin", "size", "1", "page", String.valueOf(page), "sort", "lastName,asc")
                    .andReturn().getResponse().getContentAsString();
            seen.add(JsonPath.read(body, "$.content[0].id"));
        }
        assertThat(seen).hasSize(5);
    }

    @Test
    void tooManySearchWordsAreRefused() throws Exception {
        search("search", "a b c d e f").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SEARCH_TOO_LONG"));
    }

    // ---- auditing searches ----

    @Test
    void searchesAreAuditedWithFilterNamesAndCountButNeverTheWords() throws Exception {
        search("search", "Akello", "status", "ACTIVE").andExpect(status().isOk());

        String log = audit("actorId", nurseId, "action", "PATIENT_SEARCHED");
        assertThat(JsonPath.<String>read(log, "$.content[0].details.filters")).isEqualTo("text,status");
        assertThat(JsonPath.<String>read(log, "$.content[0].details.results")).isEqualTo("1");
        assertThat(log).doesNotContain("Akello");
    }

    @Test
    void patientsCanBeNarrowedToTheDaysTheyWereRegistered() throws Exception {
        String today = LocalDate.now(java.time.ZoneId.of("Africa/Kampala")).toString();
        String tomorrow = LocalDate.now(java.time.ZoneId.of("Africa/Kampala")).plusDays(1).toString();
        String yesterday = LocalDate.now(java.time.ZoneId.of("Africa/Kampala")).minusDays(1).toString();

        search("registeredFrom", today, "registeredTo", today).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        search("registeredFrom", tomorrow).andExpect(jsonPath("$.totalElements").value(0));
        search("registeredTo", yesterday).andExpect(jsonPath("$.totalElements").value(0));
        search("registeredFrom", "not-a-date").andExpect(status().isBadRequest());
    }
}
