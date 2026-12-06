package com.clinic.cms.pharmacy;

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
import com.clinic.cms.patient.application.PatientSafetyService;
import com.clinic.cms.patient.domain.AllergySeverity;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientAllergyRepository;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.support.ClinicalTestSupport;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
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
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PharmacyApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired PatientSafetyService safety;
    @Autowired PatientAllergyRepository allergies;
    @Autowired JdbcClient jdbc;

    private String nurse;
    private String doc;
    private String otherDoc;
    private String pharmacist;
    private UUID docId;
    private UUID pharmacistId;
    private UUID patientId;
    private String visit;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "doc2@clinic.test", "DOCTOR");
        pharmacistId = activeUser(userService, "pharm@clinic.test", "PHARMACIST").getId();
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        otherDoc = bearer(mvc, "doc2@clinic.test", PASSWORD);
        pharmacist = bearer(mvc, "pharm@clinic.test", PASSWORD);
        today = LocalDate.now(ClinicTime.ZONE);
        visit = arrive();
    }

    @AfterEach
    void cleanUp() {
        ClinicalTestSupport.clearVisits(jdbc);
        allergies.deleteAll();
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private String arrive() throws Exception {
        Patient p = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
        patientId = p.getId();
        Instant start = today.atTime(LocalTime.of(9, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(p.getId(), docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, "Fever", null));
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        return jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
    }

    private String drug(String code) {
        return jdbc.sql("select id from drugs where code = ?").param(code).query(UUID.class).single().toString();
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Receives a batch through the API and returns its id. */
    private String receive(String code, String batch, LocalDate expiry, int quantity) throws Exception {
        String body = send(pharmacist, "/pharmacy/stock/receive", "{\"drugId\":\"" + drug(code) + "\",\"batchNumber\":\"" + batch
                + "\",\"expiryDate\":\"" + expiry + "\",\"quantity\":" + quantity + ",\"supplier\":\"Joint Medical Store\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private static String item(String drugId, int quantity) {
        return "{\"drugId\":\"" + drugId + "\",\"dose\":\"1 tablet\",\"frequency\":\"Three times a day\",\"durationDays\":5,\"quantity\":"
                + quantity + ",\"instructions\":\"After food\"}";
    }

    private ResultActions prescribe(String auth, String visitId, String... items) throws Exception {
        return send(auth, "/visits/" + visitId + "/prescriptions", "{\"notes\":\"Review in a week\",\"items\":[" + String.join(",", items) + "]}");
    }

    /** Writes a prescription for one medicine as the visit's doctor and returns the id of its only item. */
    private String itemOf(String code, int quantity) throws Exception {
        String body = prescribe(doc, visit, item(drug(code), quantity)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.items[0].id");
    }

    private long onHand(String code) {
        return jdbc.sql("select coalesce(sum(quantity_on_hand), 0) from stock_batches b join drugs d on d.id = b.drug_id where d.code = ?")
                .param(code).query(Long.class).single();
    }

    @Test
    void receivedStockShowsInTheDrugListAndALowStockMedicineIsFlagged() throws Exception {
        mvc.perform(get("/api/v1/pharmacy/drugs").header(HttpHeaders.AUTHORIZATION, doc)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(20)).andExpect(jsonPath("$[?(@.code=='PARA500')].low").value(true));
        receive("PARA500", "P-001", today.plusDays(300), 500);
        mvc.perform(get("/api/v1/pharmacy/drugs").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(jsonPath("$[?(@.code=='PARA500')].onHand").value(500))
                .andExpect(jsonPath("$[?(@.code=='PARA500')].low").value(false));
    }

    @Test
    void receivingChecksTheBatchNumberExpiryAndQuantityAndRefusesTheSameBatchTwice() throws Exception {
        send(pharmacist, "/pharmacy/stock/receive", "{\"drugId\":\"" + drug("PARA500") + "\",\"batchNumber\":\"X\",\"expiryDate\":\""
                + today.minusDays(1) + "\",\"quantity\":10}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("expiryDate"));
        send(pharmacist, "/pharmacy/stock/receive", "{\"drugId\":\"" + drug("PARA500") + "\",\"batchNumber\":\"X\",\"expiryDate\":\""
                + today.plusDays(9) + "\",\"quantity\":0}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("quantity"));
        receive("PARA500", "P-001", today.plusDays(300), 100);
        send(pharmacist, "/pharmacy/stock/receive", "{\"drugId\":\"" + drug("PARA500") + "\",\"batchNumber\":\"P-001\",\"expiryDate\":\""
                + today.plusDays(300) + "\",\"quantity\":50}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BATCH_EXISTS"));
    }

    @Test
    void dispensingTakesFromTheSoonestExpiringBatchFirstAndRecordsWhichBatches() throws Exception {
        receive("PARA500", "LATE", today.plusDays(200), 10);
        receive("PARA500", "SOON", today.plusDays(30), 5);
        String item = itemOf("PARA500", 8);

        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISPENSED"))
                .andExpect(jsonPath("$.items[0].status").value("DISPENSED"))
                .andExpect(jsonPath("$.items[0].batches[0].batchNumber").value("SOON"))
                .andExpect(jsonPath("$.items[0].batches[0].quantity").value(5))
                .andExpect(jsonPath("$.items[0].batches[1].batchNumber").value("LATE"))
                .andExpect(jsonPath("$.items[0].batches[1].quantity").value(3))
                .andExpect(jsonPath("$.items[0].dispensedBy").exists());
        assertThat(onHand("PARA500")).isEqualTo(7);
        assertThat(jdbc.sql("select quantity_on_hand from stock_batches where batch_number = 'SOON'").query(Integer.class).single()).isZero();

        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_PENDING"));
        assertThat(onHand("PARA500")).isEqualTo(7);
    }

    @Test
    void dispensingChargesTheVisitTheUnitPriceTimesTheQuantityOnce() throws Exception {
        receive("PARA500", "B1", today.plusDays(200), 20);
        String item = itemOf("PARA500", 8);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isOk());
        long unit = jdbc.sql("select price_ugx from service_prices where kind = 'MEDICINE' and ref_code = 'PARA500'").query(Long.class).single();
        assertThat(jdbc.sql("select amount_ugx from billing_entries where source_ref = ?").param("RX:" + item).query(Long.class).single())
                .isEqualTo(unit * 8);
        assertThat(jdbc.sql("select count(*) from billing_entries where entry_type = 'CHARGE'").query(Long.class).single()).isEqualTo(1L);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isConflict());
        assertThat(jdbc.sql("select count(*) from billing_entries where entry_type = 'CHARGE'").query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void expiredStockIsNeverDispensed() throws Exception {
        UUID batch = UUID.randomUUID();
        jdbc.sql("insert into stock_batches (id, drug_id, batch_number, expiry_date, quantity_received, quantity_on_hand, received_by)"
                + " values (?, ?, 'OLD', ?, 100, 100, ?)").param(batch).param(UUID.fromString(drug("PARA500")))
                .param(today.minusDays(1)).param(pharmacistId).update();
        mvc.perform(get("/api/v1/pharmacy/drugs").header(HttpHeaders.AUTHORIZATION, pharmacist))
                .andExpect(jsonPath("$[?(@.code=='PARA500')].onHand").value(0))
                .andExpect(jsonPath("$[?(@.code=='PARA500')].expired").value(100));

        String item = itemOf("PARA500", 1);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(onHand("PARA500")).isEqualTo(100);
    }

    @Test
    void notEnoughStockChangesNothing() throws Exception {
        receive("PARA500", "P-001", today.plusDays(100), 4);
        String item = itemOf("PARA500", 5);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(onHand("PARA500")).isEqualTo(4);
        assertThat(jdbc.sql("select count(*) from stock_movements where movement_type = 'DISPENSE'").query(Long.class).single()).isZero();
        mvc.perform(get("/api/v1/visits/" + visit + "/prescriptions").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void twoPharmacistsDispensingTheLastStockAtTheSameMomentCannotBothSucceed() throws Exception {
        receive("PARA500", "P-001", today.plusDays(100), 5);
        String first = itemOf("PARA500", 5);
        String second = itemOf("PARA500", 5);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> one = () -> send(pharmacist, "/pharmacy/prescription-items/" + first + "/dispense", "{}")
                    .andReturn().getResponse().getStatus();
            Callable<Integer> two = () -> send(pharmacist, "/pharmacy/prescription-items/" + second + "/dispense", "{}")
                    .andReturn().getResponse().getStatus();
            List<Future<Integer>> results = pool.invokeAll(List.of(one, two));
            List<Integer> codes = List.of(results.get(0).get(), results.get(1).get());
            assertThat(codes).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(onHand("PARA500")).isZero();
    }

    @Test
    void onlyTheVisitsOwnDoctorPrescribesAndTheRequestIsChecked() throws Exception {
        prescribe(otherDoc, visit, item(drug("PARA500"), 5)).andExpect(status().isForbidden());
        send(doc, "/visits/" + visit + "/prescriptions", "{\"items\":[]}").andExpect(status().isBadRequest());
        prescribe(doc, visit, item(drug("PARA500"), 5), item(drug("PARA500"), 3)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("items"));
        prescribe(doc, visit, item(drug("PARA500"), 5)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.items[0].drug.name").value("Paracetamol"))
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"));
    }

    @Test
    void prescribingAMedicineThePatientIsAllergicToWarnsButDoesNotBlock() throws Exception {
        safety.addAllergy(docId, patientId, "Amoxicillin", "Rash", AllergySeverity.SEVERE, null);
        prescribe(doc, visit, item(drug("AMOX500"), 10)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.allergyWarnings[0]").value(org.hamcrest.Matchers.containsString("allergy to amoxicillin")));
        prescribe(doc, visit, item(drug("PARA500"), 10)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.allergyWarnings.length()").value(0));
    }

    @Test
    void onlyTheWritingDoctorCancelsAndNeverOnceSomethingWasDispensed() throws Exception {
        receive("PARA500", "P-001", today.plusDays(100), 50);
        String body = prescribe(doc, visit, item(drug("PARA500"), 5)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String rx = JsonPath.read(body, "$.id");
        String itemId = JsonPath.read(body, "$.items[0].id");

        send(otherDoc, "/pharmacy/prescriptions/" + rx + "/cancel", "{\"reason\":\"No\"}").andExpect(status().isForbidden());
        send(doc, "/pharmacy/prescriptions/" + rx + "/cancel", "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        send(doc, "/pharmacy/prescriptions/" + rx + "/cancel", "{\"reason\":\"Wrong patient\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancelReason").value("Wrong patient"));
        send(pharmacist, "/pharmacy/prescription-items/" + itemId + "/dispense", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RX_CANCELLED"));

        String second = itemOf("PARA500", 2);
        send(pharmacist, "/pharmacy/prescription-items/" + second + "/dispense", "{}").andExpect(status().isOk());
        String rx2 = jdbc.sql("select prescription_id from prescription_items where id = ?").param(UUID.fromString(second)).query(UUID.class).single().toString();
        send(doc, "/pharmacy/prescriptions/" + rx2 + "/cancel", "{\"reason\":\"Changed my mind\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RX_PARTLY_DISPENSED"));
    }

    @Test
    void theWorklistListsWhatStillNeedsDispensingOldestFirst() throws Exception {
        receive("PARA500", "P-001", today.plusDays(100), 50);
        String first = itemOf("PARA500", 2);
        itemOf("PARA500", 3);
        mvc.perform(get("/api/v1/pharmacy/prescriptions").header(HttpHeaders.AUTHORIZATION, pharmacist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].items[0].id").value(first));
        send(pharmacist, "/pharmacy/prescription-items/" + first + "/dispense", "{}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/pharmacy/prescriptions").header(HttpHeaders.AUTHORIZATION, pharmacist))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/pharmacy/prescriptions?finished=true").header(HttpHeaders.AUTHORIZATION, pharmacist))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("DISPENSED"));
    }

    @Test
    void adjustmentsNeedAReasonCannotTakeABatchBelowZeroAndAreLogged() throws Exception {
        String batch = receive("PARA500", "P-001", today.plusDays(100), 10);
        send(pharmacist, "/pharmacy/stock/batches/" + batch + "/adjust", "{\"delta\":-3,\"reason\":\" \"}").andExpect(status().isBadRequest());
        send(pharmacist, "/pharmacy/stock/batches/" + batch + "/adjust", "{\"delta\":-11,\"reason\":\"Counted wrong\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCK_BELOW_ZERO"));
        send(pharmacist, "/pharmacy/stock/batches/" + batch + "/adjust", "{\"delta\":-3,\"reason\":\"Damaged in storage\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.quantityOnHand").value(7));
        assertThat(jdbc.sql("select count(*) from stock_movements where movement_type = 'ADJUSTMENT' and quantity = -3 and reason = 'Damaged in storage'")
                .query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void theDatabaseItselfRefusesNegativeStockAndEditsToTheMovementLogAndDispensedItems() throws Exception {
        String batch = receive("PARA500", "P-001", today.plusDays(100), 10);
        assertThatThrownBy(() -> jdbc.sql("update stock_batches set quantity_on_hand = -1 where id = ?").param(UUID.fromString(batch)).update())
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("delete from stock_movements").update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");

        String item = itemOf("PARA500", 1);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isOk());
        assertThatThrownBy(() -> jdbc.sql("update prescription_items set quantity = 99 where id = ?").param(UUID.fromString(item)).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed");
    }

    @Test
    void eachStepIsAuditedWithoutDosingOrNotes() throws Exception {
        receive("PARA500", "P-001", today.plusDays(100), 10);
        String item = itemOf("PARA500", 2);
        send(pharmacist, "/pharmacy/prescription-items/" + item + "/dispense", "{}").andExpect(status().isOk());

        List<String> actions = jdbc.sql("select action from audit_log where action in ('STOCK_RECEIVED','PRESCRIPTION_WRITTEN','MEDICINE_DISPENSED')"
                + " and actor_id in (?, ?) order by occurred_at, id").param(pharmacistId).param(docId).query(String.class).list();
        assertThat(actions).containsExactly("STOCK_RECEIVED", "PRESCRIPTION_WRITTEN", "MEDICINE_DISPENSED");
        assertThat(jdbc.sql("select count(*) from audit_log where actor_id in (?, ?) and (details::text like '%After food%'"
                + " or details::text like '%Review in a week%' or details::text like '%Three times%')").param(pharmacistId).param(docId)
                .query(Long.class).single()).isZero();
    }
}
