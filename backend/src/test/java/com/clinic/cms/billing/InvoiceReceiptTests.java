package com.clinic.cms.billing;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
class InvoiceReceiptTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired JdbcClient jdbc;

    private String accountant;
    private String nurse;
    private String admin;
    private UUID accountantId;
    private UUID docId;
    private Patient grace;
    private String visit;

    @BeforeEach
    void setUp() throws Exception {
        accountantId = activeUser(userService, "accounts@clinic.test", "ACCOUNTANT").getId();
        activeUser(userService, "nurse@clinic.test", "NURSE");
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        accountant = bearer(mvc, "accounts@clinic.test", PASSWORD);
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        grace = patient("Grace", "Akello");
        visit = arrive(grace);
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("alter table invoices disable trigger user").update();
        jdbc.sql("delete from invoices").update();
        jdbc.sql("alter table invoices enable trigger user").update();
        jdbc.sql("alter table billing_entries disable trigger user").update();
        jdbc.sql("delete from billing_entries").update();
        jdbc.sql("alter table billing_entries enable trigger user").update();
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Patient patient(String first, String last) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    private String arrive(Patient p) throws Exception {
        return arrive(p, 9);
    }

    private String arrive(Patient p, int hour) throws Exception {
        Instant start = LocalDate.now(ClinicTime.ZONE).atTime(LocalTime.of(hour, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(p.getId(), docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, "Fever", null));
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        return jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions read(String auth, String path) throws Exception {
        return mvc.perform(get("/api/v1/billing" + path).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private String chargeOnVisit(String visitId, long amount, String what) throws Exception {
        String body = send(accountant, "/patients/" + grace.getId() + "/charges",
                "{\"description\":\"" + what + "\",\"amountUgx\":" + amount + ",\"visitId\":\"" + visitId + "\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.visitId").value(visitId))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String pay(long amount) throws Exception {
        String body = send(accountant, "/patients/" + grace.getId() + "/payments",
                "{\"amountUgx\":" + amount + ",\"method\":\"CASH\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void everyPaymentGetsItsOwnReceiptNumberInOrder() throws Exception {
        chargeOnVisit(visit, 50_000, "Consultation");
        String first = pay(10_000);
        String second = pay(5_000);
        String a = JsonPath.read(read(accountant, "/entries/" + first + "/receipt").andReturn().getResponse().getContentAsString(), "$.receiptNumber");
        String b = JsonPath.read(read(accountant, "/entries/" + second + "/receipt").andReturn().getResponse().getContentAsString(), "$.receiptNumber");
        assertThat(a).matches("RCT-\\d{6}");
        assertThat(b).matches("RCT-\\d{6}");
        assertThat(Integer.parseInt(b.substring(4))).isGreaterThan(Integer.parseInt(a.substring(4)));
    }

    @Test
    void aReceiptShowsTheBalanceAtThatMomentAndPrintsTheSameLater() throws Exception {
        chargeOnVisit(visit, 50_000, "Consultation");
        String first = pay(10_000);
        String firstDoc = read(accountant, "/entries/" + first + "/receipt").andExpect(status().isOk())
                .andExpect(jsonPath("$.amountUgx").value(10_000))
                .andExpect(jsonPath("$.balanceAfterUgx").value(40_000))
                .andExpect(jsonPath("$.voided").value(false))
                .andExpect(jsonPath("$.patient.patientNumber").exists())
                .andExpect(jsonPath("$.clinic.name").value("IHUMURE LIFE CENTER"))
                .andReturn().getResponse().getContentAsString();

        chargeOnVisit(visit, 20_000, "Lab fee");
        pay(25_000);
        String again = read(accountant, "/entries/" + first + "/receipt").andReturn().getResponse().getContentAsString();
        assertThat(again).isEqualTo(firstDoc);
    }

    @Test
    void aReversedPaymentsReceiptIsMarkedVoid() throws Exception {
        chargeOnVisit(visit, 50_000, "Consultation");
        String paid = pay(10_000);
        send(accountant, "/entries/" + paid + "/reverse", "{\"reason\":\"Wrong patient\"}").andExpect(status().isCreated());
        read(accountant, "/entries/" + paid + "/receipt").andExpect(jsonPath("$.voided").value(true));
    }

    @Test
    void onlyPaymentsHaveReceipts() throws Exception {
        String charge = chargeOnVisit(visit, 50_000, "Consultation");
        read(accountant, "/entries/" + charge + "/receipt").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_A_PAYMENT"));
    }

    @Test
    void administratorsMayReadButNotIssue() throws Exception {
        chargeOnVisit(visit, 50_000, "Consultation");
        send(admin, "/visits/" + visit + "/invoice", "").andExpect(status().isForbidden());
        send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk());
        read(admin, "/visits/" + visit + "/invoice").andExpect(status().isOk());
    }

    @Test
    void anInvoiceListsTheVisitsChargesWithAStableNumber() throws Exception {
        chargeOnVisit(visit, 30_000, "Consultation");
        chargeOnVisit(visit, 20_000, "Lab fee");
        String body = send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceNumber").value(org.hamcrest.Matchers.matchesPattern("INV-\\d{6}")))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.totalUgx").value(50_000))
                .andExpect(jsonPath("$.issuedTotalUgx").value(50_000))
                .andReturn().getResponse().getContentAsString();

        // Issuing again returns the same invoice rather than a second one.
        String second = send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(second, "$.invoiceNumber")).isEqualTo(JsonPath.<String>read(body, "$.invoiceNumber"));
        assertThat(jdbc.sql("select count(*) from invoices").query(Long.class).single()).isEqualTo(1L);
        read(accountant, "/visits/" + visit + "/invoice").andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceNumber").value(JsonPath.<String>read(body, "$.invoiceNumber")));
    }

    @Test
    void aVisitWithNoChargesCannotBeInvoiced() throws Exception {
        send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTHING_TO_INVOICE"));
        read(accountant, "/visits/" + visit + "/invoice").andExpect(status().isNotFound());
    }

    @Test
    void anInvoicedVisitTakesNoMoreCharges() throws Exception {
        chargeOnVisit(visit, 30_000, "Consultation");
        send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk());
        send(accountant, "/patients/" + grace.getId() + "/charges",
                "{\"description\":\"Late\",\"amountUgx\":1000,\"visitId\":\"" + visit + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVOICE_ISSUED"));
        // A charge with no visit is not affected.
        send(accountant, "/patients/" + grace.getId() + "/charges", "{\"description\":\"Other\",\"amountUgx\":1000}")
                .andExpect(status().isCreated());
    }

    @Test
    void aChargeCanOnlyGoOnTheSamePatientsVisit() throws Exception {
        Patient peter = patient("Peter", "Okello");
        String theirs = arrive(peter, 11);
        send(accountant, "/patients/" + grace.getId() + "/charges",
                "{\"description\":\"Consultation\",\"amountUgx\":1000,\"visitId\":\"" + theirs + "\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("visitId"));
        send(accountant, "/patients/" + grace.getId() + "/charges",
                "{\"description\":\"Consultation\",\"amountUgx\":1000,\"visitId\":\"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void aReversedChargeShowsStruckOffAndTheTotalFallsButTheIssuedFigureStays() throws Exception {
        String keep = chargeOnVisit(visit, 30_000, "Consultation");
        String wrong = chargeOnVisit(visit, 20_000, "Wrong item");
        send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk());
        send(accountant, "/entries/" + wrong + "/reverse", "{\"reason\":\"Entered twice\"}").andExpect(status().isCreated());
        read(accountant, "/visits/" + visit + "/invoice")
                .andExpect(jsonPath("$.totalUgx").value(30_000))
                .andExpect(jsonPath("$.issuedTotalUgx").value(50_000))
                .andExpect(jsonPath("$.lines[?(@.reversed == true)].amountUgx").value(20_000));
        assertThat(keep).isNotBlank();
    }

    @Test
    void theVisitListShowsWhichVisitsAreInvoiced() throws Exception {
        chargeOnVisit(visit, 30_000, "Consultation");
        read(accountant, "/patients/" + grace.getId() + "/visits").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(visit))
                .andExpect(jsonPath("$[0].invoiceNumber").doesNotExist());
        send(accountant, "/visits/" + visit + "/invoice", "").andExpect(status().isOk());
        read(accountant, "/patients/" + grace.getId() + "/visits")
                .andExpect(jsonPath("$[0].invoiceNumber").value(org.hamcrest.Matchers.startsWith("INV-")));
    }

    @Test
    void invoicesAreFrozenAndAuditedWithoutDescriptions() throws Exception {
        chargeOnVisit(visit, 30_000, "Consultation");
        String body = send(accountant, "/visits/" + visit + "/invoice", "").andReturn().getResponse().getContentAsString();
        assertThatThrownBy(() -> jdbc.sql("update invoices set total_ugx = 1").update()).hasMessageContaining("frozen");
        assertThatThrownBy(() -> jdbc.sql("delete from invoices").update()).hasMessageContaining("frozen");
        assertThat(JsonPath.<String>read(body, "$.invoiceNumber")).isNotBlank();

        assertThat(jdbc.sql("select count(*) from audit_log where action = 'INVOICE_ISSUED' and actor_id = ?")
                .param(accountantId).query(Long.class).single()).isEqualTo(1L);
        String details = jdbc.sql("select cast(details as text) from audit_log where action = 'INVOICE_ISSUED' and actor_id = ?")
                .param(accountantId).query(String.class).single();
        assertThat(details).doesNotContain("Consultation");
    }

    @Test
    void theDatabaseKeepsReceiptsAndVisitLinksToTheRightKindOfEntry() {
        assertThatThrownBy(() -> jdbc.sql("""
                insert into billing_entries (id, patient_id, entry_type, amount_ugx, description, receipt_number)
                values (gen_random_uuid(), ?, 'CHARGE', 100, 'x', 'RCT-999999')
                """).param(grace.getId()).update()).hasMessageContaining("ck_billing_receipt_only_payment");
        assertThatThrownBy(() -> jdbc.sql("""
                insert into billing_entries (id, patient_id, entry_type, amount_ugx, payment_method, visit_id)
                values (gen_random_uuid(), ?, 'PAYMENT', 100, 'CASH', ?)
                """).param(grace.getId()).param(UUID.fromString(visit)).update()).hasMessageContaining("ck_billing_visit_only_charge");
    }
}
