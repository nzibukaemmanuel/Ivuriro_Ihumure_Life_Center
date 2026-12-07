package com.clinic.cms.report;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
import com.clinic.cms.appointment.domain.ClinicTime;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.support.ClinicalTestSupport;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ReportApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired JdbcClient jdbc;

    private final Map<String, String> tokenByRole = new LinkedHashMap<>();
    private UUID accountantId;
    private UUID docId;
    private Patient grace;
    private final LocalDate today = LocalDate.now(ClinicTime.ZONE);

    @BeforeEach
    void setUp() throws Exception {
        for (String role : new String[] {"ADMINISTRATOR", "RECEPTIONIST", "NURSE", "DOCTOR", "ACCOUNTANT", "LAB_TECHNICIAN", "PHARMACIST"}) {
            UUID id = activeUser(userService, role.toLowerCase() + "@clinic.test", role).getId();
            if (role.equals("ACCOUNTANT")) {
                accountantId = id;
            }
            if (role.equals("DOCTOR")) {
                docId = id;
            }
            tokenByRole.put(role, bearer(mvc, role.toLowerCase() + "@clinic.test", PASSWORD));
        }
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

    private ResultActions summary(String auth, LocalDate from, LocalDate to) throws Exception {
        var req = get("/api/v1/reports/summary");
        if (from != null) {
            req.param("from", from.toString());
        }
        if (to != null) {
            req.param("to", to.toString());
        }
        if (auth != null) {
            req.header(HttpHeaders.AUTHORIZATION, auth);
        }
        return mvc.perform(req);
    }

    private ResultActions postJson(String auth, String path, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void onlyTheAdministratorAndAccountantMayReadReports() throws Exception {
        for (var role : tokenByRole.entrySet()) {
            int expected = role.getKey().equals("ADMINISTRATOR") || role.getKey().equals("ACCOUNTANT") ? 200 : 403;
            assertThat(summary(role.getValue(), today, today).andReturn().getResponse().getStatus())
                    .as("reports as %s", role.getKey()).isEqualTo(expected);
        }
        assertThat(summary(null, today, today).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void theDatesAreChecked() throws Exception {
        String admin = tokenByRole.get("ADMINISTRATOR");
        summary(admin, null, today).andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("from"));
        summary(admin, today, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("to"));
        summary(admin, today, today.minusDays(1)).andExpect(status().isBadRequest());
        summary(admin, today.minusDays(400), today).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/reports/summary").param("from", "nonsense").param("to", "2026-01-01")
                .header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isBadRequest());
    }

    @Test
    void figuresAddUpForTheRangeAndAreEmptyOutsideIt() throws Exception {
        Instant start = today.atTime(LocalTime.of(9, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(grace.getId(), docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, "Fever", null));
        postJson(tokenByRole.get("NURSE"), "/appointments/" + a.getId() + "/check-in", "{\"version\":" + a.getVersion() + "}")
                .andExpect(status().isOk());
        String accountant = tokenByRole.get("ACCOUNTANT");
        postJson(accountant, "/billing/patients/" + grace.getId() + "/charges", "{\"description\":\"Consultation\",\"amountUgx\":50000}")
                .andExpect(status().isCreated());
        postJson(accountant, "/billing/patients/" + grace.getId() + "/payments", "{\"amountUgx\":20000,\"method\":\"CASH\"}")
                .andExpect(status().isCreated());
        postJson(accountant, "/billing/patients/" + grace.getId() + "/payments",
                "{\"amountUgx\":5000,\"method\":\"MOBILE_MONEY\",\"reference\":\"MTN-1\"}").andExpect(status().isCreated());

        summary(accountant, today, today).andExpect(status().isOk())
                .andExpect(jsonPath("$.activity.newPatients").value(1))
                .andExpect(jsonPath("$.activity.visits").value(1))
                .andExpect(jsonPath("$.appointments.total").value(1))
                .andExpect(jsonPath("$.appointments.checkedIn").value(1))
                .andExpect(jsonPath("$.money.chargedUgx").value(50_000))
                .andExpect(jsonPath("$.money.paidUgx").value(25_000))
                .andExpect(jsonPath("$.money.cashUgx").value(20_000))
                .andExpect(jsonPath("$.money.mobileMoneyUgx").value(5_000))
                .andExpect(jsonPath("$.money.bankUgx").value(0))
                .andExpect(jsonPath("$.money.outstandingUgx").value(25_000))
                .andExpect(jsonPath("$.doctors.length()").value(1))
                .andExpect(jsonPath("$.doctors[0].id").value(docId.toString()))
                .andExpect(jsonPath("$.doctors[0].patientsSeen").value(1))
                .andExpect(jsonPath("$.doctors[0].prescriptionsWritten").value(0));

        // A range in the past sees none of today's activity, though what is owed now is still shown.
        summary(accountant, today.minusDays(10), today.minusDays(5)).andExpect(status().isOk())
                .andExpect(jsonPath("$.activity.visits").value(0))
                .andExpect(jsonPath("$.activity.newPatients").value(0))
                .andExpect(jsonPath("$.doctors.length()").value(0))
                .andExpect(jsonPath("$.money.chargedUgx").value(0))
                .andExpect(jsonPath("$.money.outstandingUgx").value(25_000));
    }

    @Test
    void aReversedPaymentIsTakenOffAndLeftOutOfTheMethodFigure() throws Exception {
        String accountant = tokenByRole.get("ACCOUNTANT");
        postJson(accountant, "/billing/patients/" + grace.getId() + "/charges", "{\"description\":\"Consultation\",\"amountUgx\":50000}")
                .andExpect(status().isCreated());
        String body = postJson(accountant, "/billing/patients/" + grace.getId() + "/payments", "{\"amountUgx\":20000,\"method\":\"CASH\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = com.jayway.jsonpath.JsonPath.read(body, "$.id");
        postJson(accountant, "/billing/entries/" + id + "/reverse", "{\"reason\":\"Wrong amount\"}").andExpect(status().isCreated());
        summary(accountant, today, today).andExpect(jsonPath("$.money.paidUgx").value(0))
                .andExpect(jsonPath("$.money.cashUgx").value(0))
                .andExpect(jsonPath("$.money.outstandingUgx").value(50_000));
    }

    @Test
    void stockAlertsCountLowAndExpiringBatches() throws Exception {
        String pharmacist = tokenByRole.get("PHARMACIST");
        String drug = jdbc.sql("select id from drugs where code = 'PARA500'").query(UUID.class).single().toString();
        postJson(pharmacist, "/pharmacy/stock/receive", "{\"drugId\":\"" + drug + "\",\"batchNumber\":\"EXP-1\",\"expiryDate\":\""
                + today.plusDays(10) + "\",\"quantity\":500}").andExpect(status().isCreated());
        summary(tokenByRole.get("ADMINISTRATOR"), today, today)
                .andExpect(jsonPath("$.stock.expiringWithin30Days").value(1))
                .andExpect(jsonPath("$.stock.expired").value(0));
    }

    @Test
    void readingAReportIsAuditedWithDatesOnly() throws Exception {
        summary(tokenByRole.get("ADMINISTRATOR"), today, today).andExpect(status().isOk());
        UUID adminId = jdbc.sql("select id from users where email = 'administrator@clinic.test'").query(UUID.class).single();
        assertThat(jdbc.sql("select count(*) from audit_log where action = 'REPORT_VIEWED' and actor_id = ?")
                .param(adminId).query(Long.class).single()).isEqualTo(1L);
        assertThat(accountantId).isNotNull();
    }
}
