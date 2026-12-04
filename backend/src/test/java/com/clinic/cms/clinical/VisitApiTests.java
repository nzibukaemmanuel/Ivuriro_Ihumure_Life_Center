package com.clinic.cms.clinical;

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
import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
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
class VisitApiTests {

    private static final String VITALS = "\"temperatureC\":38.4,\"pulseBpm\":96,\"systolicMmhg\":120,\"diastolicMmhg\":80,"
            + "\"respiratoryRate\":18,\"oxygenPercent\":97,\"weightKg\":70.0,\"heightCm\":175.0,\"painScore\":3";

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired JdbcClient jdbc;

    private String nurse;
    private String doctorToken;
    private String desk;
    private UUID nurseId;
    private UUID doctor;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        nurseId = activeUser(userService, "nurse@clinic.test", "NURSE").getId();
        doctor = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doctorToken = bearer(mvc, "doc@clinic.test", PASSWORD);
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        today = LocalDate.now(ClinicTime.ZONE);
    }

    @AfterEach
    void cleanUp() {
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        hours.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Patient patient(String first, String last) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    /** Checks the patient in (through the API, as a nurse would) and returns the visit id. */
    private String arrive(Patient p, String reason) throws Exception {
        Instant start = today.atTime(LocalTime.of(9, 0)).atZone(ClinicTime.ZONE).toInstant()
                .plusSeconds(1800L * appointments.count());
        Appointment a = appointments.saveAndFlush(new Appointment(p.getId(), doctor, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, reason, null));
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        return jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
    }

    private ResultActions assess(String auth, String visit, String json) throws Exception {
        return mvc.perform(post("/api/v1/visits/" + visit + "/assessments").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String vitals, String complaint, String priority) {
        return "{" + (vitals.isEmpty() ? "" : vitals + ",") + "\"chiefComplaint\":\"" + complaint + "\",\"priority\":\"" + priority + "\"}";
    }

    private ResultActions visit(String auth, String id) throws Exception {
        return mvc.perform(get("/api/v1/visits/" + id).header(HttpHeaders.AUTHORIZATION, auth));
    }

    @Test
    void checkingInOpensAWaitingVisitCarryingTheReason() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever for three days");
        visit(nurse, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.priority").value("ROUTINE"))
                .andExpect(jsonPath("$.chiefComplaint").value("Fever for three days"))
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"))
                .andExpect(jsonPath("$.latest").isEmpty())
                .andExpect(jsonPath("$.provider.id").value(doctor.toString()));
    }

    @Test
    void aWalkInOpensAVisitToo() throws Exception {
        Patient p = patient("Peter", "Okello");
        hours.saveAndFlush(new ProviderWorkingHours(doctor, today.getDayOfWeek(), LocalTime.of(0, 0), LocalTime.of(23, 55), 5, null));
        mvc.perform(post("/api/v1/appointments/walk-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"" + p.getId() + "\",\"providerId\":\"" + doctor + "\",\"reason\":\"Cough\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/visits").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].chiefComplaint").value("Cough"))
                .andExpect(jsonPath("$[0].status").value("WAITING"));
    }

    @Test
    void recordingVitalsMakesThePatientReadyForTheDoctorAndWorksOutBmi() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever");
        assess(nurse, id, body(VITALS, "Fever and headache", "URGENT")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY_FOR_DOCTOR"))
                .andExpect(jsonPath("$.priority").value("URGENT"))
                .andExpect(jsonPath("$.chiefComplaint").value("Fever and headache"))
                .andExpect(jsonPath("$.latest.temperatureC").value(38.4))
                .andExpect(jsonPath("$.latest.bmi").value(22.9))
                .andExpect(jsonPath("$.latest.recordedBy").value("Test NURSE"))
                .andExpect(jsonPath("$.history.length()").value(1));
    }

    @Test
    void aCorrectionAddsANewReadingAndKeepsTheOldOne() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever");
        assess(nurse, id, body("\"temperatureC\":83.0", "x", "ROUTINE")).andExpect(status().isBadRequest());
        assess(nurse, id, body("\"temperatureC\":38.0", "Fever", "ROUTINE")).andExpect(status().isCreated());
        assess(nurse, id, body("\"temperatureC\":38.9", "Fever, worse", "URGENT")).andExpect(status().isCreated());

        visit(doctorToken, id).andExpect(jsonPath("$.history.length()").value(2))
                .andExpect(jsonPath("$.latest.temperatureC").value(38.9))
                .andExpect(jsonPath("$.history[1].temperatureC").value(38.0))
                .andExpect(jsonPath("$.priority").value("URGENT"));
    }

    @Test
    void impossibleOrIncompleteReadingsAreRefusedWithTheFieldNamed() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever");
        assess(nurse, id, body("\"temperatureC\":55", "x", "ROUTINE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("temperatureC"));
        assess(nurse, id, body("\"pulseBpm\":400", "x", "ROUTINE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("pulseBpm"));
        assess(nurse, id, body("\"painScore\":11", "x", "ROUTINE")).andExpect(status().isBadRequest());
        assess(nurse, id, body("\"temperatureC\":37.55", "x", "ROUTINE")).andExpect(status().isBadRequest());
        assess(nurse, id, body("", "x", "ROUTINE")).andExpect(status().isBadRequest());
        assess(nurse, id, body("\"systolicMmhg\":120", "x", "ROUTINE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("diastolicMmhg"));
        assess(nurse, id, body("\"systolicMmhg\":70,\"diastolicMmhg\":90", "x", "ROUTINE")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("systolicMmhg"));
        assess(nurse, id, body("\"pulseBpm\":80", " ", "ROUTINE")).andExpect(status().isBadRequest());
        assess(nurse, id, "{\"pulseBpm\":80,\"chiefComplaint\":\"x\"}").andExpect(status().isBadRequest());
        visit(nurse, id).andExpect(jsonPath("$.status").value("WAITING")).andExpect(jsonPath("$.history.length()").value(0));
    }

    @Test
    void anUnknownVisitIsNotFound() throws Exception {
        String ghost = UUID.randomUUID().toString();
        visit(nurse, ghost).andExpect(status().isNotFound());
        assess(nurse, ghost, body(VITALS, "x", "ROUTINE")).andExpect(status().isNotFound());
    }

    @Test
    void theDayListPutsThePatientsToBeSeenFirstMostUrgentFirst() throws Exception {
        String routine = arrive(patient("Rita", "Routine"), "Check-up");
        String emergency = arrive(patient("Emma", "Emergency"), "Collapsed");
        String urgent = arrive(patient("Una", "Urgent"), "High fever");
        String untriaged = arrive(patient("Wanda", "Waiting"), "Back pain");
        assess(nurse, routine, body("\"pulseBpm\":70", "Check-up", "ROUTINE")).andExpect(status().isCreated());
        assess(nurse, emergency, body("\"pulseBpm\":140", "Collapsed", "EMERGENCY")).andExpect(status().isCreated());
        assess(nurse, urgent, body("\"temperatureC\":40.1", "High fever", "URGENT")).andExpect(status().isCreated());

        String json = mvc.perform(get("/api/v1/visits").header(HttpHeaders.AUTHORIZATION, doctorToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(json, "$[*].id");
        assertThat(ids).containsExactly(emergency, urgent, routine, untriaged);
        assertThat(JsonPath.<String>read(json, "$[0].latest.chiefComplaint")).isEqualTo("Collapsed");
        assertThat(JsonPath.<List<?>>read(json, "$[0].history")).isEmpty();
    }

    @Test
    void theDayListShowsOnlyTheRequestedDay() throws Exception {
        arrive(patient("Grace", "Akello"), "Fever");
        mvc.perform(get("/api/v1/visits?date=" + today.minusDays(1)).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/visits?date=" + today).header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void onlyNursesRecordVitalsAndDoctorsCanLook() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever");
        assess(doctorToken, id, body(VITALS, "x", "ROUTINE")).andExpect(status().isForbidden());
        assess(desk, id, body(VITALS, "x", "ROUTINE")).andExpect(status().isForbidden());
        assess(desk, id, "{}").andExpect(status().isForbidden());
        visit(doctorToken, id).andExpect(status().isOk());
        visit(desk, id).andExpect(status().isForbidden());
    }

    @Test
    void readingsCannotBeChangedAfterTheFact() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Fever");
        assess(nurse, id, body(VITALS, "Fever", "ROUTINE")).andExpect(status().isCreated());
        assertThatThrownBy(() -> jdbc.sql("update nursing_assessments set pulse_bpm = 60").update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from nursing_assessments").update()).hasMessageContaining("append-only");
    }

    @Test
    void everythingIsAuditedWithoutClinicalText() throws Exception {
        String id = arrive(patient("Grace", "Akello"), "Secret complaint words");
        assess(nurse, id, body(VITALS, "Private symptoms", "URGENT")).andExpect(status().isCreated());
        visit(nurse, id).andExpect(status().isOk());
        mvc.perform(get("/api/v1/visits").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isOk());

        List<String> actions = jdbc.sql("select action from audit_log where entity_type = 'VISIT' and actor_id = ? order by occurred_at, id").param(nurseId)
                .query(String.class).list();
        assertThat(actions).containsExactly("VISIT_OPENED", "ASSESSMENT_RECORDED", "VISIT_VIEWED", "VISITS_LISTED");
        assertThat(jdbc.sql("select count(*) from audit_log where actor_id = '" + nurseId + "' and (details::text like '%Secret%' or details::text like '%Private%'"
                + " or details::text like '%38.4%')").query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from audit_log where action = 'ASSESSMENT_RECORDED' and actor_id = ? and entity_id = ?")
                .param(nurseId).param(UUID.fromString(id)).query(Long.class).single()).isEqualTo(1L);
    }
}
