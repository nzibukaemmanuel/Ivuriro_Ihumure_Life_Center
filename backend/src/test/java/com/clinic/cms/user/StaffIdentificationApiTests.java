package com.clinic.cms.user;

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
import org.springframework.test.web.servlet.MvcResult;

/** Staff identification beyond name and email: staff number, phone, National ID, job title, department, licence. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class StaffIdentificationApiTests {

    private static final String ADMIN = "admin@clinic.test";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;

    private String auth;

    @BeforeEach
    void signIn() throws Exception {
        activeUser(userService, ADMIN, "ADMINISTRATOR");
        auth = bearer(mvc, ADMIN, PASSWORD);
    }

    @AfterEach
    void cleanUp() {
        tokens.deleteAll();
        users.deleteAll();
    }

    private static final java.util.concurrent.atomic.AtomicInteger NIN = new java.util.concurrent.atomic.AtomicInteger(9000);

    /** A valid request; any required detail not mentioned in {@code extra} gets a sensible default. */
    private static String body(String email, String extra) {
        StringBuilder details = new StringBuilder(extra);
        String[][] defaults = {{"phone", "0700123456"}, {"nationalId", "ZZ%012d".formatted(NIN.incrementAndGet())},
                {"jobTitle", "Medical Officer"}, {"department", "Outpatient (OPD)"}};
        for (String[] d : defaults) {
            if (!extra.contains("\"" + d[0] + "\"")) {
                details.append(details.isEmpty() ? "" : ",").append("\"").append(d[0]).append("\":\"").append(d[1]).append("\"");
            }
        }
        return "{\"email\":\"" + email + "\",\"fullName\":\"Dr Test\",\"temporaryPassword\":\"temporary passphrase two\","
                + "\"roleCodes\":[\"DOCTOR\"]," + details + "}";
    }

    private MvcResult create(String email, String extra) throws Exception {
        return mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(body(email, extra))).andReturn();
    }

    private static String idOf(MvcResult r) throws Exception {
        return JsonPath.read(r.getResponse().getContentAsString(), "$.id");
    }

    @Test
    void everyAccountGetsAStaffNumberAndTheyDiffer() throws Exception {
        MvcResult a = create("a@clinic.test", "");
        MvcResult b = create("b@clinic.test", "");
        String first = JsonPath.read(a.getResponse().getContentAsString(), "$.staffNumber");
        String second = JsonPath.read(b.getResponse().getContentAsString(), "$.staffNumber");
        assertThat(first).matches("STF-\\d{6}");
        assertThat(second).matches("STF-\\d{6}").isNotEqualTo(first);
    }

    @Test
    void identificationIsStoredCleanedAndReturned() throws Exception {
        MvcResult created = create("dr@clinic.test", "\"phone\":\"0700 123 456\",\"nationalId\":\"cm12345678abcd\","
                + "\"jobTitle\":\" Medical Officer \",\"department\":\"Outpatient\",\"professionalLicenseNumber\":\"umdpc/1234\"");
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        mvc.perform(get("/api/v1/users/" + idOf(created)).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+256700123456"))
                .andExpect(jsonPath("$.nationalId").value("CM12345678ABCD"))
                .andExpect(jsonPath("$.jobTitle").value("Medical Officer"))
                .andExpect(jsonPath("$.department").value("Outpatient"))
                .andExpect(jsonPath("$.professionalLicenseNumber").value("UMDPC/1234"));
    }

    @Test
    void phoneNationalIdJobTitleAndDepartmentAreRequiredButTheLicenceIsNot() throws Exception {
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bare@clinic.test\",\"fullName\":\"Bare\","
                                + "\"temporaryPassword\":\"temporary passphrase two\",\"roleCodes\":[\"NURSE\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[?(@.field=='phone')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field=='nationalId')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field=='jobTitle')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field=='department')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field=='professionalLicenseNumber')]").doesNotExist());
        assertThat(users.existsByEmail("bare@clinic.test")).isFalse();

        MvcResult noLicence = create("nolicence@clinic.test", "");
        assertThat(noLicence.getResponse().getStatus()).isEqualTo(201);
        mvc.perform(get("/api/v1/users/" + idOf(noLicence)).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.professionalLicenseNumber").doesNotExist());
    }

    @Test
    void badPhoneAndNationalIdAreRejectedNamingTheFields() throws Exception {
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content(body("bad@clinic.test", "\"phone\":\"12345\",\"nationalId\":\"SHORT\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[?(@.field=='phone')]").exists())
                .andExpect(jsonPath("$.violations[?(@.field=='nationalId')]").exists());
        assertThat(users.existsByEmail("bad@clinic.test")).isFalse();
    }

    @Test
    void twoPeopleCannotShareANationalIdOrLicence() throws Exception {
        create("one@clinic.test", "\"nationalId\":\"CM12345678ABCD\",\"professionalLicenseNumber\":\"LIC-1\"");
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content(body("two@clinic.test", "\"nationalId\":\"CM12345678ABCD\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STAFF_NATIONAL_ID_TAKEN"));
        mvc.perform(post("/api/v1/users").header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content(body("two@clinic.test", "\"professionalLicenseNumber\":\"lic-1\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STAFF_LICENSE_TAKEN"));
    }

    @Test
    void updateReplacesDetailsAndAnAccountMayKeepItsOwnNationalId() throws Exception {
        String id = idOf(create("edit@clinic.test", "\"nationalId\":\"CM12345678ABCD\",\"jobTitle\":\"Intern\""));
        mvc.perform(put("/api/v1/users/" + id).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Dr Test\",\"roleCodes\":[\"DOCTOR\"],\"nationalId\":\"CM12345678ABCD\","
                                + "\"jobTitle\":\"Senior Doctor\",\"department\":\"Outpatient (OPD)\",\"phone\":\"+256711000111\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobTitle").value("Senior Doctor"))
                .andExpect(jsonPath("$.phone").value("+256711000111"))
                .andExpect(jsonPath("$.nationalId").value("CM12345678ABCD"));
        // Leaving a required detail out is refused.
        mvc.perform(put("/api/v1/users/" + id).header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Dr Test\",\"roleCodes\":[\"DOCTOR\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchFindsAnAccountByStaffNumber() throws Exception {
        MvcResult created = create("find@clinic.test", "");
        String number = JsonPath.read(created.getResponse().getContentAsString(), "$.staffNumber");
        mvc.perform(get("/api/v1/users").param("search", number).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("find@clinic.test"));
    }
}
