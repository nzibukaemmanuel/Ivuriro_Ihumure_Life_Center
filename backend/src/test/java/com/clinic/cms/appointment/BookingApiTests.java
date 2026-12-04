package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.domain.ClinicTime;
import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.User;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired ProviderTimeOffRepository timeOff;
    @Autowired JdbcClient jdbc;

    private String desk;
    private UUID doctor;
    private UUID otherDoctor;
    private Patient grace;
    private Patient peter;
    private LocalDate monday;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        doctor = activeUser(userService, "doc1@clinic.test", "DOCTOR").getId();
        otherDoctor = activeUser(userService, "doc2@clinic.test", "DOCTOR").getId();
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        grace = patient("Grace", "Akello");
        peter = patient("Peter", "Okello");
        monday = LocalDate.now(ClinicTime.ZONE).plusDays(7).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        for (UUID d : List.of(doctor, otherDoctor)) {
            hours.saveAndFlush(new ProviderWorkingHours(d, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(10, 0), 30, null));
        }
    }

    @AfterEach
    void cleanUp() {
        appointments.deleteAll();
        timeOff.deleteAll();
        hours.deleteAll();
        patients.deleteAll();
        tokens.deleteAll();
        users.deleteAll();
    }

    private Patient patient(String first, String last) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    private Instant at(String time) {
        return monday.atTime(LocalTime.parse(time)).atZone(ClinicTime.ZONE).toInstant();
    }

    private static String body(UUID patient, UUID provider, Instant start, String reason) {
        return "{\"patientId\":\"" + patient + "\",\"providerId\":\"" + provider + "\",\"startsAt\":\"" + start + "\""
                + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
    }

    private ResultActions book(String auth, String json) throws Exception {
        return mvc.perform(post("/api/v1/appointments").header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions book(Patient p, UUID provider, String time) throws Exception {
        return book(desk, body(p.getId(), provider, at(time), null));
    }

    @Test
    void booksAFreeSlotAndReturnsWhoWhenAndWhy() throws Exception {
        String json = book(desk, body(grace.getId(), doctor, at("08:30"), "  Fever for three days ")).andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/appointments/")))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.source").value("BOOKED"))
                .andExpect(jsonPath("$.reason").value("Fever for three days"))
                .andExpect(jsonPath("$.startsAt").value(at("08:30").toString()))
                .andExpect(jsonPath("$.endsAt").value(at("09:00").toString()))
                .andExpect(jsonPath("$.patient.fullName").value("Grace Akello"))
                .andExpect(jsonPath("$.patient.patientNumber").value(grace.getPatientNumber()))
                .andExpect(jsonPath("$.provider.fullName").value("Test DOCTOR"))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");

        mvc.perform(get("/api/v1/appointments/" + id).header(HttpHeaders.AUTHORIZATION, desk))
                .andExpect(status().isOk()).andExpect(jsonPath("$.patient.fullName").value("Grace Akello"));
    }

    @Test
    void theBookedSlotIsNoLongerOfferedAndCannotBeBookedAgain() throws Exception {
        book(grace, doctor, "08:30").andExpect(status().isCreated());
        book(peter, doctor, "08:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        book(peter, doctor, "09:00").andExpect(status().isCreated()); // the next slot is fine
        book(peter, otherDoctor, "08:30").andExpect(status().isCreated()); // another provider, same time, fine
    }

    @Test
    void onlyRealSlotsCanBeBooked() throws Exception {
        for (String time : List.of("08:40", "10:00", "07:30", "12:00")) {
            book(grace, doctor, time).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        }
        // a day the provider does not work, and a time in the past
        book(desk, body(grace.getId(), doctor, at("08:30").plusSeconds(86400), null)).andExpect(status().isConflict());
        book(desk, body(grace.getId(), doctor, Instant.parse("2020-01-06T05:30:00Z"), null)).andExpect(status().isConflict());
        assertThat(appointments.count()).isZero();
    }

    @Test
    void aPatientCannotBeBookedWithTwoProvidersAtTheSameTime() throws Exception {
        book(grace, doctor, "08:30").andExpect(status().isCreated());
        book(grace, otherDoctor, "08:30").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ALREADY_BOOKED"));
        book(grace, otherDoctor, "09:00").andExpect(status().isCreated()); // back to back is fine
    }

    @Test
    void unknownArchivedAndDeactivatedAreRefusedWithClearCodes() throws Exception {
        book(desk, body(UUID.randomUUID(), doctor, at("08:30"), null)).andExpect(status().isNotFound());
        book(desk, body(grace.getId(), UUID.randomUUID(), at("08:30"), null)).andExpect(status().isNotFound());

        Patient archived = patient("Old", "Record");
        archived.archive(null, "Duplicate");
        patients.saveAndFlush(archived);
        book(archived, doctor, "08:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_ARCHIVED"));

        User d = users.findById(otherDoctor).orElseThrow();
        d.deactivate();
        users.save(d);
        book(grace, otherDoctor, "08:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROVIDER_INACTIVE"));
    }

    @Test
    void missingOrOversizedFieldsAreReportedByName() throws Exception {
        book(desk, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[*].field").value(org.hamcrest.Matchers.containsInAnyOrder("patientId", "providerId", "startsAt")));
        book(desk, body(grace.getId(), doctor, at("08:30"), "x".repeat(301))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("reason"));
    }

    @Test
    void bookingAndOpeningAreAuditedWithoutTheVisitReason() throws Exception {
        String json = book(desk, body(grace.getId(), doctor, at("08:30"), "Private complaint")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.id");
        mvc.perform(get("/api/v1/appointments/" + id).header(HttpHeaders.AUTHORIZATION, desk)).andExpect(status().isOk());

        var actions = jdbc.sql("select action from audit_log where entity_id = ? order by occurred_at")
                .param(UUID.fromString(id)).query(String.class).list();
        assertThat(actions).containsExactly("APPOINTMENT_BOOKED", "APPOINTMENT_VIEWED");
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Private%'")
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Akello%'")
                .query(Long.class).single()).isZero();
    }

    @Test
    void permissionsPerRole() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        activeUser(userService, "doc3@clinic.test", "DOCTOR");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        String admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        String doctorAuth = bearer(mvc, "doc3@clinic.test", PASSWORD);

        // nurses and administrators may not book, whatever they send
        book(nurse, "{}").andExpect(status().isForbidden());
        book(admin, "{}").andExpect(status().isForbidden());
        // doctors may book follow-ups
        book(doctorAuth, body(grace.getId(), doctor, at("08:30"), null)).andExpect(status().isCreated());

        String id = JsonPath.read(book(desk, body(peter.getId(), doctor, at("09:00"), null)).andReturn().getResponse().getContentAsString(), "$.id");
        for (String auth : List.of(nurse, admin, doctorAuth, desk)) {
            mvc.perform(get("/api/v1/appointments/" + id).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk());
        }
        mvc.perform(request(HttpMethod.GET, "/api/v1/appointments/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/appointments/" + UUID.randomUUID()).header(HttpHeaders.AUTHORIZATION, desk)).andExpect(status().isNotFound());
    }

    @Test
    void twoPeopleBookingTheSameSlotAtTheSameMomentGetExactlyOneWinner() throws Exception {
        int attempts = 6;
        List<Patient> people = java.util.stream.IntStream.range(0, attempts).mapToObj(i -> patient("Racer", "No" + i)).toList();
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<org.springframework.mock.web.MockHttpServletResponse>> results = people.stream().map(p -> pool.submit(() -> {
                go.await();
                return book(p, doctor, "08:30").andReturn().getResponse();
            })).toList();
            go.countDown();
            int created = 0;
            int refused = 0;
            for (Future<org.springframework.mock.web.MockHttpServletResponse> f : results) {
                var response = f.get();
                int s = response.getStatus();
                if (s == 201) {
                    created++;
                } else if (s == 409) {
                    refused++;
                    assertThat((String) JsonPath.read(response.getContentAsString(), "$.code"))
                            .as("a specific reason, never a generic conflict").isIn("SLOT_TAKEN", "SLOT_NOT_AVAILABLE");
                }
            }
            assertThat(created).as("exactly one booking wins").isEqualTo(1);
            assertThat(refused).as("everyone else is told it is taken").isEqualTo(attempts - 1);
            assertThat(appointments.count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
