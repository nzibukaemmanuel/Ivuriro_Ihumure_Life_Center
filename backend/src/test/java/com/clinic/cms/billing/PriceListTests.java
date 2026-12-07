package com.clinic.cms.billing;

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
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.support.ClinicalTestSupport;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.UUID;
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

/** The default price list (editable by the Accountant) and the credit notes that reversals produce. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PriceListTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired JdbcClient jdbc;

    private String accountant;
    private String admin;
    private String nurse;
    private Patient grace;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "accounts@clinic.test", "ACCOUNTANT");
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        activeUser(userService, "nurse@clinic.test", "NURSE");
        accountant = bearer(mvc, "accounts@clinic.test", PASSWORD);
        admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        grace = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("delete from price_changes").update();
        jdbc.sql("update service_prices set price_ugx = 15000, updated_by = null where kind = 'CONSULTATION'").update();
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions read(String auth, String path) throws Exception {
        return mvc.perform(get("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions setPrice(String auth, String id, String json) throws Exception {
        return mvc.perform(put("/api/v1/billing/prices/" + id).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String consultationPriceId() {
        return jdbc.sql("select id from service_prices where kind = 'CONSULTATION'").query(UUID.class).single().toString();
    }

    @Test
    void theDefaultPriceListCoversConsultationEveryLabTestAndEveryMedicine() throws Exception {
        read(accountant, "/prices").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(
                1 + jdbc.sql("select count(*) from lab_tests").query(Integer.class).single()
                        + jdbc.sql("select count(*) from drugs").query(Integer.class).single()));
        assertThat(jdbc.sql("select count(*) from service_prices where price_ugx <= 0").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select price_ugx from service_prices where kind = 'CONSULTATION'").query(Long.class).single())
                .isEqualTo(15_000L);
    }

    @Test
    void accountantsAndAdministratorsReadButOnlyTheAccountantChangesPrices() throws Exception {
        read(admin, "/prices").andExpect(status().isOk());
        read(nurse, "/prices").andExpect(status().isForbidden());
        String id = consultationPriceId();
        setPrice(admin, id, "{\"priceUgx\":20000}").andExpect(status().isForbidden());
        setPrice(nurse, id, "{\"priceUgx\":20000}").andExpect(status().isForbidden());
        setPrice(accountant, id, "{\"priceUgx\":20000}").andExpect(status().isOk()).andExpect(jsonPath("$.priceUgx").value(20_000))
                .andExpect(jsonPath("$.updatedBy").exists());
        assertThat(jdbc.sql("select price_ugx from service_prices where id = ?").param(UUID.fromString(id)).query(Long.class).single())
                .isEqualTo(20_000L);
    }

    @Test
    void aPriceMustBeAWholeAmountInRangeAndEachChangeIsAudited() throws Exception {
        String id = consultationPriceId();
        setPrice(accountant, id, "{\"priceUgx\":-1}").andExpect(status().isBadRequest());
        setPrice(accountant, id, "{\"priceUgx\":100000001}").andExpect(status().isBadRequest());
        setPrice(accountant, id, "{}").andExpect(status().isBadRequest());
        setPrice(accountant, UUID.randomUUID().toString(), "{\"priceUgx\":5}").andExpect(status().isNotFound());

        setPrice(accountant, id, "{\"priceUgx\":18000}").andExpect(status().isOk());
        String details = jdbc.sql("select details::text from audit_log where action = 'PRICE_CHANGED' and details::text like '%18000%'").query(String.class).single();
        assertThat(details).contains("15000").contains("18000").doesNotContain("Consultation");
    }

    @Test
    void everyChangeIsKeptAndShownNewestFirstToAnyoneWhoMayReadPrices() throws Exception {
        String id = consultationPriceId();
        setPrice(accountant, id, "{\"priceUgx\":20000}").andExpect(status().isOk());
        setPrice(accountant, id, "{\"priceUgx\":25000}").andExpect(status().isOk());

        read(admin, "/prices/" + id + "/history").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].oldUgx").value(20_000)).andExpect(jsonPath("$[0].newUgx").value(25_000))
                .andExpect(jsonPath("$[1].oldUgx").value(15_000)).andExpect(jsonPath("$[1].changedBy").exists());
        read(nurse, "/prices/" + id + "/history").andExpect(status().isForbidden());
        read(accountant, "/prices/" + UUID.randomUUID() + "/history").andExpect(status().isNotFound());
    }

    private String chargeFor(long amount) throws Exception {
        String body = send(accountant, "/patients/" + grace.getId() + "/charges",
                "{\"description\":\"Dressing\",\"amountUgx\":" + amount + "}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.automatic").value(false)).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void reversingAChargeGivesANumberedCreditNoteThatPrintsTheSameLater() throws Exception {
        String charge = chargeFor(12_000);
        String second = chargeFor(3_000);
        String r1 = JsonPath.read(send(accountant, "/entries/" + charge + "/reverse", "{\"reason\":\"Charged twice\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.creditNoteNumber").value(org.hamcrest.Matchers.matchesPattern("CN-\\d{6}")))
                .andReturn().getResponse().getContentAsString(), "$.id");
        String r2 = JsonPath.read(send(accountant, "/entries/" + second + "/reverse", "{\"reason\":\"Wrong patient\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        String doc = read(admin, "/entries/" + r1 + "/credit-note").andExpect(status().isOk())
                .andExpect(jsonPath("$.amountUgx").value(12_000)).andExpect(jsonPath("$.reason").value("Charged twice"))
                .andExpect(jsonPath("$.chargeDescription").value("Dressing"))
                .andExpect(jsonPath("$.patient.patientNumber").exists())
                .andExpect(jsonPath("$.clinic.name").value("IHUMURE LIFE CENTER")).andReturn().getResponse().getContentAsString();
        String a = JsonPath.read(doc, "$.creditNoteNumber");
        String b = JsonPath.read(read(accountant, "/entries/" + r2 + "/credit-note").andReturn().getResponse().getContentAsString(),
                "$.creditNoteNumber");
        assertThat(Integer.parseInt(b.substring(3))).isGreaterThan(Integer.parseInt(a.substring(3)));
        assertThat(read(admin, "/entries/" + r1 + "/credit-note").andReturn().getResponse().getContentAsString()).isEqualTo(doc);
        read(nurse, "/entries/" + r1 + "/credit-note").andExpect(status().isForbidden());
    }

    @Test
    void onlyReversedChargesHaveCreditNotes() throws Exception {
        String charge = chargeFor(5_000);
        read(accountant, "/entries/" + charge + "/credit-note").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_A_CREDIT_NOTE"));
    }
}
