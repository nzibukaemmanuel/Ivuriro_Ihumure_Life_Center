package com.clinic.cms.billing;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.time.ZoneId;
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

/** The end-of-day cash-up and the patient statement. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CashUpStatementTests {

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
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions read(String auth, String path) throws Exception {
        return mvc.perform(get("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private String id(ResultActions r) throws Exception {
        return JsonPath.read(r.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("Africa/Kampala")).toString();
    }

    private String charge(long amount) throws Exception {
        return id(send(accountant, "/patients/" + grace.getId() + "/charges", "{\"description\":\"Consultation\",\"amountUgx\":" + amount + "}"));
    }

    private String pay(String auth, long amount, String method, String ref) throws Exception {
        return id(send(auth, "/patients/" + grace.getId() + "/payments",
                "{\"amountUgx\":" + amount + ",\"method\":\"" + method + "\"" + (ref == null ? "" : ",\"reference\":\"" + ref + "\"") + "}"));
    }

    @Test
    void theCashUpAddsUpTheDaysPaymentsByMethodAndByWhoTookThem() throws Exception {
        charge(100_000);
        pay(accountant, 20_000, "CASH", null);
        pay(accountant, 10_000, "MOBILE_MONEY", "MTN-1");
        pay(admin, 5_000, "BANK", "SLIP-9");
        String wrong = pay(accountant, 7_000, "CASH", null);
        send(accountant, "/entries/" + wrong + "/reverse", "{\"reason\":\"Wrong amount\"}").andExpect(status().isCreated());

        read(admin, "/cash-up?date=" + today()).andExpect(status().isOk())
                .andExpect(jsonPath("$.cashUgx").value(20_000)).andExpect(jsonPath("$.mobileMoneyUgx").value(10_000))
                .andExpect(jsonPath("$.bankUgx").value(5_000)).andExpect(jsonPath("$.totalUgx").value(35_000))
                .andExpect(jsonPath("$.paymentCount").value(3)).andExpect(jsonPath("$.reversedUgx").value(7_000))
                .andExpect(jsonPath("$.takers.length()").value(2)).andExpect(jsonPath("$.takers[0].totalUgx").value(30_000))
                .andExpect(jsonPath("$.takers[1].totalUgx").value(5_000))
                .andExpect(jsonPath("$.payments.length()").value(4))
                .andExpect(jsonPath("$.payments[3].reversed").value(true))
                .andExpect(jsonPath("$.payments[0].patientName").value("Grace Akello"));
    }

    @Test
    void refundsComeOffTheDaysCashAndShowOnTheStatement() throws Exception {
        String big = charge(40_000);
        pay(accountant, 30_000, "CASH", null);
        send(accountant, "/entries/" + big + "/reverse", "{\"reason\":\"Entered by mistake\"}").andExpect(status().isCreated());
        send(accountant, "/patients/" + grace.getId() + "/refunds", "{\"amountUgx\":12000,\"method\":\"CASH\",\"reason\":\"Charge cancelled\"}")
                .andExpect(status().isCreated());

        read(admin, "/cash-up?date=" + today()).andExpect(jsonPath("$.cashUgx").value(18_000))
                .andExpect(jsonPath("$.totalUgx").value(18_000)).andExpect(jsonPath("$.refundedUgx").value(12_000));
        read(accountant, "/patients/" + grace.getId() + "/statement").andExpect(jsonPath("$.balanceUgx").value(-18_000))
                .andExpect(jsonPath("$.lines[3].kind").value("Refund")).andExpect(jsonPath("$.lines[3].balanceUgx").value(-18_000));
    }

    @Test
    void anotherDayIsEmptyAndTheDateIsRequiredAndOnlyBillingReadersMayLook() throws Exception {
        charge(10_000);
        pay(accountant, 4_000, "CASH", null);
        read(accountant, "/cash-up?date=2020-01-01").andExpect(status().isOk()).andExpect(jsonPath("$.totalUgx").value(0))
                .andExpect(jsonPath("$.payments.length()").value(0));
        read(accountant, "/cash-up").andExpect(status().isBadRequest());
        read(nurse, "/cash-up?date=" + today()).andExpect(status().isForbidden());
        assertThat(jdbc.sql("select count(*) from audit_log where action = 'CASH_UP_VIEWED'").query(Long.class).single()).isGreaterThanOrEqualTo(2L);
    }

    @Test
    void aStatementListsEveryLineWithTheBalanceAfterEach() throws Exception {
        charge(30_000);
        charge(20_000);
        pay(accountant, 15_000, "CASH", null);
        String paid = pay(admin, 5_000, "MOBILE_MONEY", "MTN-2");

        read(admin, "/patients/" + grace.getId() + "/statement").andExpect(status().isOk())
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"))
                .andExpect(jsonPath("$.clinic.name").value("IHUMURE LIFE CENTER"))
                .andExpect(jsonPath("$.chargedUgx").value(50_000)).andExpect(jsonPath("$.paidUgx").value(20_000))
                .andExpect(jsonPath("$.balanceUgx").value(30_000))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[0].balanceUgx").value(30_000)).andExpect(jsonPath("$.lines[1].balanceUgx").value(50_000))
                .andExpect(jsonPath("$.lines[2].balanceUgx").value(35_000)).andExpect(jsonPath("$.lines[3].balanceUgx").value(30_000))
                .andExpect(jsonPath("$.lines[3].creditUgx").value(5_000)).andExpect(jsonPath("$.lines[3].number").value(org.hamcrest.Matchers.startsWith("RCT-")))
                .andExpect(jsonPath("$.lines[3].description").value("mobile money MTN-2"));
        assertThat(paid).isNotBlank();
        read(nurse, "/patients/" + grace.getId() + "/statement").andExpect(status().isForbidden());
        read(admin, "/patients/00000000-0000-0000-0000-000000000000/statement").andExpect(status().isNotFound());
    }
}
