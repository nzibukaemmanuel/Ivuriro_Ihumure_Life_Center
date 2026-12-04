package com.clinic.cms.notification;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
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
class NotificationApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired JdbcClient jdbc;

    private String nurse;
    private String doc;
    private String tech;
    private String pharmacist;
    private UUID docId;
    private String visit;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        docId = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        activeUser(userService, "tech@clinic.test", "LAB_TECHNICIAN");
        activeUser(userService, "pharm@clinic.test", "PHARMACIST");
        nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        doc = bearer(mvc, "doc@clinic.test", PASSWORD);
        tech = bearer(mvc, "tech@clinic.test", PASSWORD);
        pharmacist = bearer(mvc, "pharm@clinic.test", PASSWORD);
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

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions inbox(String auth) throws Exception {
        return mvc.perform(get("/api/v1/notifications").header(HttpHeaders.AUTHORIZATION, auth));
    }

    private String orderHb() throws Exception {
        String testId = jdbc.sql("select id from lab_tests where code = 'HB'").query(UUID.class).single().toString();
        String body = send(doc, "/visits/" + visit + "/lab-orders", "{\"testId\":\"" + testId + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private long version(String orderId) {
        return jdbc.sql("select version from lab_orders where id = ?").param(UUID.fromString(orderId)).query(Long.class).single();
    }

    @Test
    void aNewLabOrderTellsTheTechniciansButNotTheDoctorWhoOrderedIt() throws Exception {
        orderHb();
        inbox(tech).andExpect(status().isOk()).andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].title").value("New lab order: HB"))
                .andExpect(jsonPath("$.items[0].link").value("/laboratory"))
                .andExpect(jsonPath("$.items[0].read").value(false));
        inbox(doc).andExpect(jsonPath("$.unread").value(0));
        inbox(pharmacist).andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void aVerifiedResultTellsTheOrderingDoctorWithoutNamingThePatient() throws Exception {
        String id = orderHb();
        send(nurse, "/lab/orders/" + id + "/collect", "{\"version\":" + version(id) + "}").andExpect(status().isOk());
        send(tech, "/lab/orders/" + id + "/result", "{\"version\":" + version(id) + ",\"value\":\"9.5\",\"abnormal\":false}")
                .andExpect(status().isOk());
        send(tech, "/lab/orders/" + id + "/verify", "{\"version\":" + version(id) + "}").andExpect(status().isOk());

        String body = inbox(doc).andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Result ready: HB (abnormal)"))
                .andExpect(jsonPath("$.items[0].link").value("/visits/" + visit))
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(body).doesNotContain("Grace").doesNotContain("Akello");
    }

    @Test
    void aNewPrescriptionTellsThePharmacistsOnly() throws Exception {
        String drugId = jdbc.sql("select id from drugs where code = 'PARA500'").query(UUID.class).single().toString();
        send(doc, "/visits/" + visit + "/prescriptions", "{\"items\":[{\"drugId\":\"" + drugId
                + "\",\"dose\":\"1 tablet\",\"frequency\":\"Three times a day\",\"durationDays\":5,\"quantity\":15}]}")
                .andExpect(status().isCreated());
        inbox(pharmacist).andExpect(jsonPath("$.unread").value(1))
                .andExpect(jsonPath("$.items[0].title").value("New prescription to dispense (1 item)"))
                .andExpect(jsonPath("$.items[0].link").value("/pharmacy"));
        inbox(tech).andExpect(jsonPath("$.unread").value(0));
        inbox(nurse).andExpect(jsonPath("$.unread").value(0));
    }

    @Test
    void peopleReadOnlyTheirOwnAndCanMarkOneOrAllRead() throws Exception {
        orderHb();
        orderHbAgain();
        String id = JsonPath.read(inbox(tech).andReturn().getResponse().getContentAsString(), "$.items[0].id");

        // Someone else cannot touch it.
        send(doc, "/notifications/" + id + "/read", "").andExpect(status().isNotFound());
        inbox(tech).andExpect(jsonPath("$.unread").value(2));

        send(tech, "/notifications/" + id + "/read", "").andExpect(status().isNoContent());
        inbox(tech).andExpect(jsonPath("$.unread").value(1));
        send(tech, "/notifications/" + id + "/read", "").andExpect(status().isNoContent());

        send(tech, "/notifications/read-all", "").andExpect(status().isNoContent());
        inbox(tech).andExpect(jsonPath("$.unread").value(0)).andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void signingInIsRequired() throws Exception {
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());
    }

    private void orderHbAgain() throws Exception {
        String testId = jdbc.sql("select id from lab_tests where code <> 'HB' order by code limit 1").query(UUID.class).single().toString();
        send(doc, "/visits/" + visit + "/lab-orders", "{\"testId\":\"" + testId + "\"}").andExpect(status().isCreated());
    }
}
