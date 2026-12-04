package com.clinic.cms.clinical;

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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TimelineApiTests {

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
    private UUID docId;
    private UUID nurseId;
    private UUID patientId;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        nurseId = activeUser(userService, "nurse@clinic.test", "NURSE").getId();
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "doc2@clinic.test", "DOCTOR");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        otherDoc = bearer(mvc, "doc2@clinic.test", PASSWORD);
        today = LocalDate.now(ClinicTime.ZONE);
        patientId = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null)).getId();
    }

    @AfterEach
    void cleanUp() {
        ClinicalTestSupport.clearVisits(jdbc);
        appointments.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    /** Checks the patient in for a new visit with the doctor and records vitals; returns the visit id. */
    private String visit(int hour, String complaint) throws Exception {
        Instant start = today.atTime(LocalTime.of(hour, 0)).atZone(ClinicTime.ZONE).toInstant();
        Appointment a = appointments.saveAndFlush(new Appointment(patientId, docId, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, complaint, null));
        mvc.perform(post("/api/v1/appointments/" + a.getId() + "/check-in").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + a.getVersion() + "}")).andExpect(status().isOk());
        String id = jdbc.sql("select id from visits where appointment_id = ?").param(a.getId()).query(UUID.class).single().toString();
        mvc.perform(post("/api/v1/visits/" + id + "/assessments").header(HttpHeaders.AUTHORIZATION, nurse)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"temperatureC\":38.4,\"pulseBpm\":90,\"chiefComplaint\":\"" + complaint + "\",\"priority\":\"ROUTINE\"}"))
                .andExpect(status().isCreated());
        return id;
    }

    private long write(String visit, String history, boolean complete) throws Exception {
        String started = mvc.perform(post("/api/v1/visits/" + visit + "/consultation/start").header(HttpHeaders.AUTHORIZATION, doc))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long version = ((Number) JsonPath.read(started, "$.version")).longValue();
        String saved = mvc.perform(put("/api/v1/visits/" + visit + "/consultation").header(HttpHeaders.AUTHORIZATION, doc)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version + ",\"history\":\"" + history + "\",\"examination\":\"\",\"plan\":\"Rest\","
                        + "\"diagnoses\":[{\"icd10Code\":\"B50.9\",\"description\":\"Malaria\",\"primary\":true}]}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        version = ((Number) JsonPath.read(saved, "$.version")).longValue();
        if (complete) {
            mvc.perform(post("/api/v1/visits/" + visit + "/consultation/complete").header(HttpHeaders.AUTHORIZATION, doc)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"version\":" + version + "}")).andExpect(status().isOk());
        }
        return version;
    }

    @Test
    void listsEveryVisitNewestFirstShowingFinishedDiagnosesButNeverAnotherDoctorsDraft() throws Exception {
        String first = visit(8, "Fever");
        write(first, "Three days of fever", true);
        String second = visit(9, "Cough");
        write(second, "Dry cough", false);

        mvc.perform(get("/api/v1/patients/" + patientId + "/timeline").header(HttpHeaders.AUTHORIZATION, otherDoc))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visitCount").value(2))
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"))
                .andExpect(jsonPath("$.visits[0].visitId").value(second))
                .andExpect(jsonPath("$.visits[0].noteStatus").value("DRAFT"))
                .andExpect(jsonPath("$.visits[0].diagnoses.length()").value(0))
                .andExpect(jsonPath("$.visits[1].visitId").value(first))
                .andExpect(jsonPath("$.visits[1].noteStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.visits[1].diagnoses[0].icd10Code").value("B50.9"))
                .andExpect(jsonPath("$.visits[1].vitals.pulseBpm").value(90))
                .andExpect(jsonPath("$.visits[1].doctor.fullName").exists());
    }

    @Test
    void aPatientWithNoVisitsHasAnEmptyHistory() throws Exception {
        mvc.perform(get("/api/v1/patients/" + patientId + "/timeline").header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visitCount").value(0))
                .andExpect(jsonPath("$.visits.length()").value(0));
    }

    @Test
    void anUnknownPatientIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/patients/" + UUID.randomUUID() + "/timeline").header(HttpHeaders.AUTHORIZATION, nurse))
                .andExpect(status().isNotFound());
    }

    @Test
    void eachLookIsAuditedWithCountsOnly() throws Exception {
        write(visit(8, "SecretComplaint"), "SecretHistory", true);
        mvc.perform(get("/api/v1/patients/" + patientId + "/timeline").header(HttpHeaders.AUTHORIZATION, nurse)).andExpect(status().isOk());

        assertThat(jdbc.sql("select count(*) from audit_log where action = 'PATIENT_TIMELINE_VIEWED' and actor_id = ? and entity_id = ?")
                .param(nurseId).param(patientId).query(Long.class).single()).isEqualTo(1L);
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Secret%'").query(Long.class).single()).isZero();
    }
}
