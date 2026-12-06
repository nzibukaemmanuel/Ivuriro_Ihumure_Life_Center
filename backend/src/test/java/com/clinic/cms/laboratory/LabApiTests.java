package com.clinic.cms.laboratory;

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
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LabApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired JdbcClient jdbc;

    private String nurse;
    private String doc;
    private String otherDoc;
    private String tech;
    private UUID docId;
    private UUID techId;
    private String visit;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "doc2@clinic.test", "DOCTOR");
        techId = activeUser(userService, "tech@clinic.test", "LAB_TECHNICIAN").getId();
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        otherDoc = bearer(mvc, "doc2@clinic.test", PASSWORD);
        tech = bearer(mvc, "tech@clinic.test", PASSWORD);
        visit = arrive();
    }

    @AfterEach
    void cleanUp() {
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private String arrive() throws Exception {
        Patient p = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
        Instant start = LocalDate.now(ClinicTime.ZONE).atTime(LocalTime.of(9, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(p.getId(), docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, "Fever", null));
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        return jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
    }

    private String testId(String code) {
        return jdbc.sql("select id from lab_tests where code = ?").param(code).query(UUID.class).single().toString();
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Orders the test as the visit's doctor and returns the order's id and version. */
    private String order(String code, String priority) throws Exception {
        String body = send(doc, "/visits/" + visit + "/lab-orders",
                "{\"testId\":\"" + testId(code) + "\",\"priority\":\"" + priority + "\",\"note\":\"Fever 3 days\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("ORDERED"))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private long version(String orderId) throws Exception {
        return jdbc.sql("select version from lab_orders where id = ?").param(UUID.fromString(orderId)).query(Long.class).single();
    }

    private ResultActions collect(String orderId) throws Exception {
        return send(nurse, "/lab/orders/" + orderId + "/collect", "{\"version\":" + version(orderId) + "}");
    }

    private ResultActions result(String orderId, String value, boolean abnormal) throws Exception {
        return send(tech, "/lab/orders/" + orderId + "/result",
                "{\"version\":" + version(orderId) + ",\"value\":\"" + value + "\",\"abnormal\":" + abnormal + "}");
    }

    private ResultActions verify(String orderId) throws Exception {
        return send(tech, "/lab/orders/" + orderId + "/verify", "{\"version\":" + version(orderId) + "}");
    }

    @Test
    void aTestGoesFromOrderToVerifiedResultAndNumbersAreFlaggedAgainstTheRange() throws Exception {
        String id = order("HB", "ROUTINE");
        collect(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COLLECTED"));
        result(id, "9.50", false).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESULTED"))
                .andExpect(jsonPath("$.result.value").value("9.5")).andExpect(jsonPath("$.result.flag").value("LOW"));
        verify(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.verifiedBy").exists());

        mvc.perform(get("/api/v1/visits/" + visit + "/lab-orders").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].test.referenceRange").value("12 to 17.5 g/dL"))
                .andExpect(jsonPath("$[0].patient.fullName").value("Grace Akello"));
    }

    private long chargesFor(String sourcePrefix) {
        return jdbc.sql("select coalesce(sum(amount_ugx), 0) from billing_entries where entry_type = 'CHARGE' and source_ref like ?")
                .param(sourcePrefix + "%").query(Long.class).single();
    }

    @Test
    void verifyingAResultChargesTheVisitFromThePriceListOnceAndNothingBeforeThat() throws Exception {
        String id = order("HB", "ROUTINE");
        collect(id).andExpect(status().isOk());
        result(id, "13.0", false).andExpect(status().isOk());
        assertThat(chargesFor("LAB:")).isZero();
        verify(id).andExpect(status().isOk());
        long price = jdbc.sql("select price_ugx from service_prices where kind = 'LAB' and ref_code = 'HB'").query(Long.class).single();
        assertThat(chargesFor("LAB:")).isEqualTo(price);
        assertThat(jdbc.sql("select description from billing_entries where source_ref like 'LAB:%'").query(String.class).single())
                .isEqualTo("Haemoglobin");
        verify(id).andExpect(status().isConflict());
        assertThat(chargesFor("LAB:")).isEqualTo(price);
    }

    @Test
    void nothingIsChargedWhenThePriceIsZeroOrTheVisitAlreadyHasAnInvoice() throws Exception {
        jdbc.sql("update service_prices set price_ugx = 0 where kind = 'LAB' and ref_code = 'HB'").update();
        try {
            String id = order("HB", "ROUTINE");
            collect(id).andExpect(status().isOk());
            result(id, "13.0", false).andExpect(status().isOk());
            verify(id).andExpect(status().isOk());
            assertThat(chargesFor("LAB:")).isZero();
        } finally {
            jdbc.sql("update service_prices set price_ugx = 8000 where kind = 'LAB' and ref_code = 'HB'").update();
        }
        UUID visitId = UUID.fromString(visit);
        UUID patient = jdbc.sql("select patient_id from visits where id = ?").param(visitId).query(UUID.class).single();
        jdbc.sql("insert into invoices (id, invoice_number, patient_id, visit_id, total_ugx) values (gen_random_uuid(), 'INV-999999', ?, ?, 1)")
                .param(patient).param(visitId).update();
        String id = order("RBS", "ROUTINE");
        collect(id).andExpect(status().isOk());
        result(id, "5.0", false).andExpect(status().isOk());
        verify(id).andExpect(status().isOk());
        assertThat(chargesFor("LAB:")).isZero();
    }

    @Test
    void aWrittenResultIsFlaggedByTheTechnician() throws Exception {
        String id = order("MRDT", "URGENT");
        collect(id).andExpect(status().isOk());
        result(id, "Positive", true).andExpect(status().isOk()).andExpect(jsonPath("$.result.flag").value("ABNORMAL"));
    }

    @Test
    void aResultCannotBeEnteredBeforeTheSpecimenIsCollectedAndMustBeANumberForNumericTests() throws Exception {
        String id = order("HB", "ROUTINE");
        result(id, "12", false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SPECIMEN_NOT_COLLECTED"));
        collect(id).andExpect(status().isOk());
        result(id, "lots", false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.violations[0].field").value("value"));
        verify(id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_NOT_RESULTED"));
    }

    @Test
    void aResultCanBeCorrectedBeforeVerificationButNotAfter() throws Exception {
        String id = order("HB", "ROUTINE");
        collect(id).andExpect(status().isOk());
        result(id, "9", false).andExpect(status().isOk());
        result(id, "13", false).andExpect(status().isOk()).andExpect(jsonPath("$.result.flag").value("NORMAL"));
        verify(id).andExpect(status().isOk());

        result(id, "14", false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_FINAL"));
        assertThatThrownBy(() -> jdbc.sql("update lab_orders set result_value = '99' where id = ?").param(UUID.fromString(id)).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> jdbc.sql("delete from lab_orders where id = ?").param(UUID.fromString(id)).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("never deleted");
    }

    @Test
    void onlyTheVisitsOwnDoctorOrdersAndOnlyTheOrderingDoctorCancels() throws Exception {
        send(otherDoc, "/visits/" + visit + "/lab-orders", "{\"testId\":\"" + testId("HB") + "\"}").andExpect(status().isForbidden());

        String id = order("HB", "ROUTINE");
        send(otherDoc, "/lab/orders/" + id + "/cancel", "{\"version\":" + version(id) + ",\"reason\":\"Not needed\"}")
                .andExpect(status().isForbidden());
        send(doc, "/lab/orders/" + id + "/cancel", "{\"version\":" + version(id) + ",\"reason\":\" \"}").andExpect(status().isBadRequest());
        send(doc, "/lab/orders/" + id + "/cancel", "{\"version\":" + version(id) + ",\"reason\":\"Ordered by mistake\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Ordered by mistake"));
        collect(id).andExpect(status().isConflict());
    }

    @Test
    void anOrderWithResultsCannotBeCancelled() throws Exception {
        String id = order("HB", "ROUTINE");
        collect(id).andExpect(status().isOk());
        result(id, "13", false).andExpect(status().isOk());
        send(doc, "/lab/orders/" + id + "/cancel", "{\"version\":" + version(id) + ",\"reason\":\"Changed my mind\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAB_CANNOT_CANCEL"));
    }

    @Test
    void aStaleVersionIsRefused() throws Exception {
        String id = order("HB", "ROUTINE");
        send(nurse, "/lab/orders/" + id + "/collect", "{\"version\":" + (version(id) + 5) + "}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
    }

    @Test
    void theWorklistShowsOpenWorkWithUrgentFirstAndVerifiedOnRequest() throws Exception {
        String routine = order("HB", "ROUTINE");
        String urgent = order("MRDT", "URGENT");
        mvc.perform(get("/api/v1/lab/orders").header(HttpHeaders.AUTHORIZATION, tech))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(urgent)).andExpect(jsonPath("$[1].id").value(routine));

        collect(routine).andExpect(status().isOk());
        result(routine, "13", false).andExpect(status().isOk());
        verify(routine).andExpect(status().isOk());
        mvc.perform(get("/api/v1/lab/orders").header(HttpHeaders.AUTHORIZATION, tech))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/lab/orders?status=VERIFIED").header(HttpHeaders.AUTHORIZATION, tech))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(routine));
    }

    @Test
    void theCatalogueListsTheTests() throws Exception {
        mvc.perform(get("/api/v1/lab/tests").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(17));
    }

    @Test
    void eachStepIsAuditedWithoutTheResultValueOrNote() throws Exception {
        String id = order("HB", "ROUTINE");
        collect(id).andExpect(status().isOk());
        result(id, "9.5", false).andExpect(status().isOk());
        verify(id).andExpect(status().isOk());

        var actions = jdbc.sql("select action from audit_log where entity_type = 'LAB_ORDER' and entity_id = ? order by occurred_at, id")
                .param(UUID.fromString(id)).query(String.class).list();
        assertThat(actions).containsExactly("LAB_ORDERED", "LAB_SPECIMEN_COLLECTED", "LAB_RESULT_ENTERED", "LAB_RESULT_VERIFIED");
        assertThat(jdbc.sql("select count(*) from audit_log where entity_type = 'LAB_ORDER' and (details::text like '%9.5%'"
                + " or details::text like '%Fever 3 days%')").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from audit_log where action = 'LAB_RESULT_VERIFIED' and actor_id = ?")
                .param(techId).query(Long.class).single()).isEqualTo(1L);
    }
}
