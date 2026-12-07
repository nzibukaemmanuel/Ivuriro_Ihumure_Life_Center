package com.clinic.cms.clinical;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import java.util.List;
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
class ConsultationApiTests {

    private static final String MALARIA = "{\"icd10Code\":\"B50.9\",\"description\":\"Malaria\",\"primary\":true}";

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
    private String desk;
    private UUID docId;
    private UUID docUserId;
    private LocalDate today;
    private String visit;
    private UUID appointmentId;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        docUserId = docId;
        activeUser(userService, "doc2@clinic.test", "DOCTOR");
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        otherDoc = bearer(mvc, "doc2@clinic.test", PASSWORD);
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        today = LocalDate.now(ClinicTime.ZONE);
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
        Instant start = today.atTime(LocalTime.of(9, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(p.getId(), docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, "Fever", null));
        appointmentId = a.getId();
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        return jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
    }

    private void triage() throws Exception {
        mvc.perform(post("/api/v1/visits/" + visit + "/assessments").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"pulseBpm\":80,\"chiefComplaint\":\"Fever\",\"priority\":\"ROUTINE\"}")).andExpect(status().isCreated());
    }

    private ResultActions call(String method, String auth, String path, String json) throws Exception {
        var req = switch (method) {
            case "PUT" -> put("/api/v1/visits/" + visit + path);
            case "GET" -> get("/api/v1/visits/" + visit + path);
            default -> post("/api/v1/visits/" + visit + path);
        };
        return mvc.perform(req.header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON)
                .content(json == null ? "" : json));
    }

    private long start() throws Exception {
        triage();
        String body = call("POST", doc, "/consultation/start", null).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.version")).longValue();
    }

    private static String note(long version, String history, String plan, String diagnoses) {
        return "{\"version\":" + version + ",\"history\":\"" + history + "\",\"examination\":\"Febrile\",\"plan\":\"" + plan
                + "\",\"diagnoses\":[" + diagnoses + "]}";
    }

    private long save(long version, String diagnoses) throws Exception {
        String body = call("PUT", doc, "/consultation", note(version, "Fever 3 days", "Artemether-lumefantrine", diagnoses))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.version")).longValue();
    }

    @Test
    void aPatientWhoHasNotHadVitalsTakenCannotBeSeenYet() throws Exception {
        call("POST", doc, "/consultation/start", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_TRIAGED"));
    }

    @Test
    void startingOpensADraftAndPutsTheVisitInConsultation() throws Exception {
        triage();
        call("POST", doc, "/consultation/start", null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"))
                .andExpect(jsonPath("$.doctor.fullName").value("Test DOCTOR"));
        call("GET", nurse, "", null).andExpect(jsonPath("$.status").value("IN_CONSULTATION"));
        // starting again returns the same note instead of making a second one
        call("POST", doc, "/consultation/start", null).andExpect(status().isCreated());
        assertThat(jdbc.sql("select count(*) from consultations").query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void onlyTheVisitsOwnDoctorWritesTheNote() throws Exception {
        triage();
        call("POST", otherDoc, "/consultation/start", null).andExpect(status().isForbidden());
        call("POST", nurse, "/consultation/start", null).andExpect(status().isForbidden());
        long v = ((Number) JsonPath.read(call("POST", doc, "/consultation/start", null).andReturn().getResponse()
                .getContentAsString(), "$.version")).longValue();
        call("PUT", otherDoc, "/consultation", note(v, "x", "y", MALARIA)).andExpect(status().isForbidden());
        call("POST", otherDoc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isForbidden());
        // others who treat patients can still read it
        call("GET", otherDoc, "/consultation", null).andExpect(status().isOk());
        call("GET", desk, "/consultation", null).andExpect(status().isForbidden());
    }

    @Test
    void aDraftCanBeSavedRepeatedlyAndTheFirstDiagnosisBecomesTheMainOne() throws Exception {
        long v = start();
        long v2 = save(v, "{\"icd10Code\":\"b50.9\",\"description\":\"Malaria\"},{\"description\":\"Dehydration\"}");
        assertThat(v2).isGreaterThan(v);
        call("GET", doc, "/consultation", null)
                .andExpect(jsonPath("$.history").value("Fever 3 days"))
                .andExpect(jsonPath("$.diagnoses.length()").value(2))
                .andExpect(jsonPath("$.diagnoses[0].icd10Code").value("B50.9"))
                .andExpect(jsonPath("$.diagnoses[0].primary").value(true))
                .andExpect(jsonPath("$.diagnoses[1].icd10Code").isEmpty())
                .andExpect(jsonPath("$.diagnoses[1].primary").value(false));
        long v3 = save(v2, "{\"description\":\"Dehydration\",\"primary\":true}");
        assertThat(v3).isGreaterThan(v2);
        call("GET", doc, "/consultation", null).andExpect(jsonPath("$.diagnoses.length()").value(1));
    }

    @Test
    void savingOverSomeoneElsesNewerVersionIsRefused() throws Exception {
        long v = start();
        save(v, MALARIA);
        call("PUT", doc, "/consultation", note(v, "stale", "stale", MALARIA)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
    }

    @Test
    void badDiagnosesAreRefused() throws Exception {
        long v = start();
        call("PUT", doc, "/consultation", note(v, "x", "y", "{\"icd10Code\":\"MALARIA\",\"description\":\"Malaria\"}"))
                .andExpect(status().isBadRequest());
        call("PUT", doc, "/consultation", note(v, "x", "y", MALARIA + "," + MALARIA)).andExpect(status().isBadRequest());
        call("PUT", doc, "/consultation", note(v, "x", "y", "{\"description\":\" \"}")).andExpect(status().isBadRequest());
        call("PUT", doc, "/consultation", "{\"history\":\"x\"}").andExpect(status().isBadRequest());
    }

    @Test
    void completingNeedsHistoryPlanAndADiagnosis() throws Exception {
        long v = start();
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations.length()").value(3));
        call("GET", nurse, "", null).andExpect(jsonPath("$.status").value("IN_CONSULTATION"));
    }

    @Test
    void completingFreezesTheNoteFinishesTheVisitAndTheAppointment() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        call("GET", nurse, "", null).andExpect(jsonPath("$.status").value("COMPLETED"));
        assertThat(appointments.findById(appointmentId).orElseThrow().getStatus().name()).isEqualTo("COMPLETED");

        call("PUT", doc, "/consultation", note(v + 1, "changed", "changed", MALARIA)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSULTATION_COMPLETED"));
        call("POST", doc, "/consultation/complete", "{\"version\":" + (v + 1) + "}").andExpect(status().isConflict());
    }

    @Test
    void completingChargesTheConsultationFeeFromThePriceListOnce() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isOk());
        assertThat(jdbc.sql("select amount_ugx from billing_entries where entry_type = 'CHARGE' and source_ref like 'CONSULT:%'")
                .query(Long.class).single()).isEqualTo(15_000L);
        call("POST", doc, "/consultation/complete", "{\"version\":" + (v + 1) + "}").andExpect(status().isConflict());
        assertThat(jdbc.sql("select count(*) from billing_entries").query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void theDoctorsOwnFeeReplacesThePriceListAndZeroMeansNoCharge() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + ",\"feeUgx\":-5}").andExpect(status().isBadRequest());
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + ",\"feeUgx\":45000}").andExpect(status().isOk());
        assertThat(jdbc.sql("select amount_ugx from billing_entries where entry_type = 'CHARGE' and source_ref like 'CONSULT:%'")
                .query(Long.class).single()).isEqualTo(45_000L);
    }

    @Test
    void aFeeOfZeroLeavesTheVisitUncharged() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + ",\"feeUgx\":0}").andExpect(status().isOk());
        assertThat(jdbc.sql("select count(*) from billing_entries").query(Long.class).single()).isZero();
    }

    @Test
    void theDatabaseRefusesChangesToACompletedNote() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isOk());
        assertThatThrownBy(() -> jdbc.sql("update consultations set history = 'edited'").update())
                .hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> jdbc.sql("delete from consultations").update()).hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> jdbc.sql("update consultation_diagnoses set description = 'edited'").update())
                .hasMessageContaining("cannot be changed");
        assertThatThrownBy(() -> jdbc.sql("delete from consultation_diagnoses").update()).hasMessageContaining("cannot be changed");
    }

    @Test
    void addendaAreForCompletedNotesOnlyAndStayForever() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/addenda", "{\"text\":\"Too early\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSULTATION_NOT_COMPLETE"));
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isOk());

        call("POST", doc, "/consultation/addenda", "{\"text\":\"Lab result: malaria slide positive\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.addenda.length()").value(1))
                .andExpect(jsonPath("$.addenda[0].body").value("Lab result: malaria slide positive"))
                .andExpect(jsonPath("$.addenda[0].addedBy").value("Test DOCTOR"))
                .andExpect(jsonPath("$.addenda[0].addedAt").isNotEmpty());
        call("POST", doc, "/consultation/addenda", "{\"text\":\" \"}").andExpect(status().isBadRequest());
        call("POST", otherDoc, "/consultation/addenda", "{\"text\":\"Not mine\"}").andExpect(status().isForbidden());
        assertThatThrownBy(() -> jdbc.sql("update consultation_addenda set body = 'x'").update()).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from consultation_addenda").update()).hasMessageContaining("append-only");
    }

    @Test
    void aVisitWithNoConsultationYetIsNotFound() throws Exception {
        call("GET", doc, "/consultation", null).andExpect(status().isNotFound());
    }

    @Test
    void commonDiagnosesCanBeSearchedByCodeOrName() throws Exception {
        mvc.perform(get("/api/v1/diagnosis-codes?search=malar").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.icd10Code=='B50.9')]").exists());
        mvc.perform(get("/api/v1/diagnosis-codes?search=B50").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(jsonPath("$[0].icd10Code").value("B50.9"));
        mvc.perform(get("/api/v1/diagnosis-codes?search=m").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void consultationActivityIsAuditedWithoutClinicalText() throws Exception {
        long v = save(start(), MALARIA);
        call("POST", doc, "/consultation/complete", "{\"version\":" + v + "}").andExpect(status().isOk());
        call("POST", doc, "/consultation/addenda", "{\"text\":\"Secret addendum words\"}").andExpect(status().isCreated());
        call("GET", doc, "/consultation", null).andExpect(status().isOk());

        List<String> actions = jdbc.sql("select action from audit_log where actor_id = ? and action like 'CONSULTATION%' "
                        + "or actor_id = ? and action = 'ADDENDUM_ADDED' order by occurred_at, id")
                .param(docUserId).param(docUserId).query(String.class).list();
        assertThat(actions).containsExactly("CONSULTATION_STARTED", "CONSULTATION_SAVED", "CONSULTATION_COMPLETED",
                "ADDENDUM_ADDED", "CONSULTATION_VIEWED");
        assertThat(jdbc.sql("select count(*) from audit_log where actor_id = ? and (details::text like '%Secret%' "
                + "or details::text like '%Fever%' or details::text like '%Malaria%')").param(docUserId).query(Long.class).single()).isZero();
    }
}
