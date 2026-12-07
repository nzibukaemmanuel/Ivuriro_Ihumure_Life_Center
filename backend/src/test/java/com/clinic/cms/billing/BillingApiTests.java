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
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class BillingApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired JdbcClient jdbc;

    private String accountant;
    private String admin;
    private UUID accountantId;
    private Patient grace;
    private Patient peter;

    @BeforeEach
    void setUp() throws Exception {
        accountantId = activeUser(userService, "accounts@clinic.test", "ACCOUNTANT").getId();
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        accountant = bearer(mvc, "accounts@clinic.test", PASSWORD);
        admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        grace = patient("Grace", "Akello");
        peter = patient("Peter", "Okello");
    }

    @AfterEach
    void cleanUp() {
        // The ledger is append-only in production. Tests switch the guard off just long enough to clean up.
        jdbc.sql("alter table invoices disable trigger user").update();
        jdbc.sql("delete from invoices").update();
        jdbc.sql("alter table invoices enable trigger user").update();
        jdbc.sql("alter table billing_entries disable trigger user").update();
        jdbc.sql("delete from billing_entries").update();
        jdbc.sql("alter table billing_entries enable trigger user").update();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Patient patient(String first, String last) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String charge(Patient p, long amount) throws Exception {
        String body = send(accountant, "/api/v1/billing/patients/" + p.getId() + "/charges",
                "{\"description\":\"Consultation\",\"amountUgx\":" + amount + "}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String pay(Patient p, long amount) throws Exception {
        String body = send(accountant, "/api/v1/billing/patients/" + p.getId() + "/payments",
                "{\"amountUgx\":" + amount + ",\"method\":\"CASH\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private ResultActions account(String auth, Patient p) throws Exception {
        return mvc.perform(get("/api/v1/billing/patients/" + p.getId()).header(HttpHeaders.AUTHORIZATION, auth));
    }

    @Test
    void balanceIsChargesMinusPayments() throws Exception {
        charge(grace, 50_000);
        charge(grace, 20_000);
        pay(grace, 30_000);

        account(accountant, grace).andExpect(status().isOk())
                .andExpect(jsonPath("$.chargedUgx").value(70_000))
                .andExpect(jsonPath("$.paidUgx").value(30_000))
                .andExpect(jsonPath("$.balanceUgx").value(40_000))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.patient.patientNumber").exists());
    }

    @Test
    void aPaymentCannotExceedWhatIsOwed() throws Exception {
        charge(grace, 10_000);
        send(accountant, "/api/v1/billing/patients/" + grace.getId() + "/payments",
                "{\"amountUgx\":10001,\"method\":\"CASH\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        send(accountant, "/api/v1/billing/patients/" + peter.getId() + "/payments",
                "{\"amountUgx\":1,\"method\":\"CASH\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(10_000));
    }

    @Test
    void aPaymentInFullClearsTheDebt() throws Exception {
        charge(grace, 10_000);
        pay(grace, 10_000);
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(0));
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, accountant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalOwedUgx").value(0));
    }

    @Test
    void amountsAreValidated() throws Exception {
        String url = "/api/v1/billing/patients/" + grace.getId() + "/charges";
        for (String amount : new String[] {"0", "-5", "100000001"}) {
            send(accountant, url, "{\"description\":\"X\",\"amountUgx\":" + amount + "}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.violations[0].field").value("amountUgx"));
        }
        send(accountant, url, "{\"description\":\"X\"}").andExpect(status().isBadRequest());
        send(accountant, url, "{\"description\":\" \",\"amountUgx\":5}").andExpect(status().isBadRequest());
    }

    @Test
    void mobileMoneyAndBankPaymentsNeedAReference() throws Exception {
        charge(grace, 20_000);
        String url = "/api/v1/billing/patients/" + grace.getId() + "/payments";
        for (String method : new String[] {"MOBILE_MONEY", "BANK"}) {
            send(accountant, url, "{\"amountUgx\":5000,\"method\":\"" + method + "\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("reference"));
        }
        send(accountant, url, "{\"amountUgx\":5000,\"method\":\"MOBILE_MONEY\",\"reference\":\"MTN-123\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.reference").value("MTN-123"))
                .andExpect(jsonPath("$.paymentMethod").value("MOBILE_MONEY"));
    }

    @Test
    void anUnknownPatientIsNotFound() throws Exception {
        String ghost = "/api/v1/billing/patients/" + UUID.randomUUID();
        send(accountant, ghost + "/charges", "{\"description\":\"X\",\"amountUgx\":5}").andExpect(status().isNotFound());
        mvc.perform(get(ghost).header(HttpHeaders.AUTHORIZATION, accountant)).andExpect(status().isNotFound());
    }

    @Test
    void reversingAPaymentRestoresTheDebtAndKeepsTheHistory() throws Exception {
        charge(grace, 10_000);
        String payment = pay(grace, 10_000);

        send(accountant, "/api/v1/billing/entries/" + payment + "/reverse", "{\"reason\":\"Wrong patient\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("PAYMENT_REVERSAL"));

        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(10_000))
                .andExpect(jsonPath("$.paidUgx").value(0))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[?(@.id=='" + payment + "')].reversed").value(true));
    }

    @Test
    void anEntryCanBeReversedOnlyOnce() throws Exception {
        charge(grace, 10_000);
        String payment = pay(grace, 4_000);
        String url = "/api/v1/billing/entries/" + payment + "/reverse";
        send(accountant, url, "{\"reason\":\"Typo\"}").andExpect(status().isCreated());
        send(accountant, url, "{\"reason\":\"Again\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_REVERSED"));
    }

    @Test
    void aReversalCannotBeReversed() throws Exception {
        String charge = charge(grace, 10_000);
        String body = send(accountant, "/api/v1/billing/entries/" + charge + "/reverse", "{\"reason\":\"Mistake\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String reversal = JsonPath.read(body, "$.id");
        send(accountant, "/api/v1/billing/entries/" + reversal + "/reverse", "{\"reason\":\"Undo\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANNOT_REVERSE_A_REVERSAL"));
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(0)).andExpect(jsonPath("$.chargedUgx").value(0));
    }

    @Test
    void cancellingAPaidChargeLeavesCreditThatCanBeRefundedButNotBeyond() throws Exception {
        String big = charge(grace, 10_000);
        pay(grace, 8_000);
        charge(grace, 1_000);
        // charged 11,000, paid 8,000; cancelling the 10,000 charge leaves charged 1,000 against 8,000 paid: credit 7,000
        send(accountant, "/api/v1/billing/entries/" + big + "/reverse", "{\"reason\":\"Mistake\"}").andExpect(status().isCreated());
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(-7_000));

        String refunds = "/api/v1/billing/patients/" + grace.getId() + "/refunds";
        send(accountant, refunds, "{\"amountUgx\":7001,\"method\":\"CASH\",\"reason\":\"Charge cancelled\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REFUND_EXCEEDS_CREDIT"));
        send(accountant, refunds, "{\"amountUgx\":3000,\"method\":\"MOBILE_MONEY\",\"reason\":\"Charge cancelled\"}")
                .andExpect(status().isBadRequest());   // mobile money needs a transaction number
        String refund = JsonPath.read(send(accountant, refunds,
                "{\"amountUgx\":3000,\"method\":\"CASH\",\"reason\":\"Charge cancelled\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(-4_000));

        send(accountant, "/api/v1/billing/entries/" + refund + "/reverse", "{\"reason\":\"Undo\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANNOT_REVERSE_A_REFUND"));
        send(accountant, refunds, "{\"amountUgx\":4000,\"method\":\"CASH\",\"reason\":\"Rest\"}").andExpect(status().isCreated());
        send(accountant, refunds, "{\"amountUgx\":1,\"method\":\"CASH\",\"reason\":\"Again\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_CREDIT"));
        send(admin, refunds, "{\"amountUgx\":1,\"method\":\"CASH\",\"reason\":\"x\"}").andExpect(status().isForbidden());
    }

    @Test
    void reversingAChargeThatNothingDependsOnWorks() throws Exception {
        String c = charge(grace, 10_000);
        send(accountant, "/api/v1/billing/entries/" + c + "/reverse", "{\"reason\":\"Entered twice\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("CHARGE_REVERSAL"));
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(0));
    }

    @Test
    void anUnknownEntryIsNotFound() throws Exception {
        send(accountant, "/api/v1/billing/entries/" + UUID.randomUUID() + "/reverse", "{\"reason\":\"x\"}")
                .andExpect(status().isNotFound());
    }

    @Test
    void debtorsAreListedLargestFirstWithTotals() throws Exception {
        charge(grace, 30_000);
        pay(grace, 10_000);
        charge(peter, 50_000);
        Patient cleared = patient("Mary", "Nakato");
        charge(cleared, 5_000);
        pay(cleared, 5_000);

        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, accountant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalOwedUgx").value(70_000))
                .andExpect(jsonPath("$.content[0].fullName").value("Peter Okello"))
                .andExpect(jsonPath("$.content[0].balanceUgx").value(50_000))
                .andExpect(jsonPath("$.content[1].balanceUgx").value(20_000))
                .andExpect(jsonPath("$.content[1].paidUgx").value(10_000))
                .andExpect(jsonPath("$.content[1].lastPaymentAt").exists());
    }

    @Test
    void theAdministratorCanLookAndTakePaymentsButNotAddOrReverseCharges() throws Exception {
        charge(grace, 10_000);
        account(admin, grace).andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isOk());
        send(admin, "/api/v1/billing/patients/" + grace.getId() + "/charges", "{\"description\":\"X\",\"amountUgx\":5}")
                .andExpect(status().isForbidden());
        send(admin, "/api/v1/billing/patients/" + grace.getId() + "/payments", "{\"amountUgx\":4000,\"method\":\"CASH\"}")
                .andExpect(status().isCreated());
        send(admin, "/api/v1/billing/patients/" + grace.getId() + "/payments", "{\"amountUgx\":3000,\"method\":\"CASH\"}")
                .andExpect(status().isCreated());
        account(admin, grace).andExpect(jsonPath("$.chargedUgx").value(10_000)).andExpect(jsonPath("$.paidUgx").value(7_000))
                .andExpect(jsonPath("$.balanceUgx").value(3_000));
        // The balance is the limit: the last instalment cannot be more than what is still owed.
        send(admin, "/api/v1/billing/patients/" + grace.getId() + "/payments", "{\"amountUgx\":3001,\"method\":\"CASH\"}")
                .andExpect(status().isConflict());
        String firstPayment = jdbc.sql("select id from billing_entries where entry_type = 'PAYMENT' order by recorded_at limit 1").query(String.class).single();
        send(admin, "/api/v1/billing/entries/" + firstPayment + "/reverse", "{\"reason\":\"Wrong\"}").andExpect(status().isForbidden());
    }

    @Test
    void forbiddenCallersAreRefusedBeforeTheirRequestIsJudged() throws Exception {
        send(admin, "/api/v1/billing/patients/" + grace.getId() + "/charges", "{}").andExpect(status().isForbidden());
    }

    @Test
    void theLedgerCannotBeChangedAfterTheFact() throws Exception {
        String id = charge(grace, 10_000);
        jdbc.sql("select 1").query(Integer.class).single();
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        jdbc.sql("update billing_entries set amount_ugx = 1 where id = ?").param(UUID.fromString(id)).update())
                .hasMessageContaining("append-only");
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        jdbc.sql("delete from billing_entries where id = ?").param(UUID.fromString(id)).update())
                .hasMessageContaining("append-only");
    }

    @Test
    void twoPaymentsAtTheSameMomentCannotBothSucceedWhenOnlyOneIsOwed() throws Exception {
        charge(grace, 10_000);
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return send(accountant, "/api/v1/billing/patients/" + grace.getId() + "/payments",
                        "{\"amountUgx\":10000,\"method\":\"CASH\"}").andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        int created = 0;
        for (Future<Integer> f : results) {
            if (f.get() == 201) {
                created++;
            }
        }
        pool.shutdown();
        assertThat(created).isEqualTo(1);
        account(accountant, grace).andExpect(jsonPath("$.balanceUgx").value(0)).andExpect(jsonPath("$.paidUgx").value(10_000));
    }

    @Test
    void everyChangeAndLookupIsAuditedWithoutFreeText() throws Exception {
        String c = charge(grace, 10_000);
        String p = pay(grace, 2_000);
        send(accountant, "/api/v1/billing/entries/" + p + "/reverse", "{\"reason\":\"Secret reason text\"}");
        account(accountant, grace).andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/debtors").header(HttpHeaders.AUTHORIZATION, accountant)).andExpect(status().isOk());

        List<String> actions = jdbc.sql("select action from audit_log where actor_id = ? and action in ('CHARGE_ADDED',"
                        + "'PAYMENT_RECORDED','BILLING_ENTRY_REVERSED','BILLING_ACCOUNT_VIEWED','DEBTORS_LISTED') order by occurred_at, id")
                .param(accountantId).query(String.class).list();
        assertThat(actions).containsExactly("CHARGE_ADDED", "PAYMENT_RECORDED", "BILLING_ENTRY_REVERSED",
                "BILLING_ACCOUNT_VIEWED", "DEBTORS_LISTED");
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Secret reason%' "
                + "or details::text like '%Consultation%' or details::text like '%Akello%'").query(Long.class).single()).isZero();
        assertThat(c).isNotBlank();
    }
}
