package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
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
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.auth.infrastructure.RefreshTokenRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.infrastructure.UserRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
class CheckInAndQueueApiTests {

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
    private Patient mary;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        doctor = activeUser(userService, "doc1@clinic.test", "DOCTOR").getId();
        otherDoctor = activeUser(userService, "doc2@clinic.test", "DOCTOR").getId();
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        grace = patient("Grace", "Akello");
        peter = patient("Peter", "Okello");
        mary = patient("Mary", "Nakato");
        today = LocalDate.now(ClinicTime.ZONE);
    }

    @AfterEach
    void cleanUp() {
        com.clinic.cms.support.ClinicalTestSupport.clearVisits(jdbc);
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

    private Instant local(LocalDate day, String time) {
        return day.atTime(LocalTime.parse(time)).atZone(ClinicTime.ZONE).toInstant();
    }

    /** An appointment inserted directly (booking through the API only allows future slots). */
    private Appointment appointment(Patient p, UUID provider, LocalDate day, String time) {
        Instant start = local(day, time);
        return appointments.saveAndFlush(new Appointment(p.getId(), provider, start, start.plusSeconds(1800),
                AppointmentSource.BOOKED, null, null));
    }

    /** Hours that cover the whole of today, so a walk-in always finds a slot whenever the test runs. */
    private void worksAllDayToday(UUID provider) {
        hours.saveAndFlush(new ProviderWorkingHours(provider, today.getDayOfWeek(), LocalTime.of(0, 0), LocalTime.of(23, 55), 5, null));
    }

    private ResultActions send(String auth, String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/appointments" + path).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions checkIn(Appointment a) throws Exception {
        return send(desk, "/" + a.getId() + "/check-in", "{\"version\":" + a.getVersion() + "}");
    }

    private ResultActions queue(String query) throws Exception {
        return mvc.perform(get("/api/v1/appointments" + query).header(HttpHeaders.AUTHORIZATION, desk));
    }

    // ---- check-in

    @Test
    void checkingInMarksArrivalAndTheAppointmentCannotBeChangedAfterwards() throws Exception {
        Appointment a = appointment(grace, doctor, today, "12:00");
        checkIn(a).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andExpect(jsonPath("$.version").value(a.getVersion() + 1));

        long v = a.getVersion() + 1;
        for (String action : List.of("check-in", "no-show")) {
            send(desk, "/" + a.getId() + "/" + action, "{\"version\":" + v + "}").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_SCHEDULED"));
        }
        send(desk, "/" + a.getId() + "/cancel", "{\"version\":" + v + ",\"reason\":\"x\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_SCHEDULED"));
    }

    @Test
    void onlyTodaysAppointmentsCanBeCheckedIn() throws Exception {
        checkIn(appointment(grace, doctor, today.plusDays(1), "09:00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_TODAY"));
        checkIn(appointment(peter, doctor, today.minusDays(1), "09:00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_TODAY"));
    }

    @Test
    void checkingInOnAStaleVersionOrTwiceAtTheSameMomentWorksOnlyOnce() throws Exception {
        Appointment a = appointment(grace, doctor, today, "12:00");
        send(desk, "/" + a.getId() + "/check-in", "{\"version\":" + (a.getVersion() + 5) + "}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = List.of(0, 1).stream().map(i -> pool.submit(() -> {
                go.await();
                return checkIn(a).andReturn().getResponse().getStatus();
            })).toList();
            go.countDown();
            List<Integer> statuses = List.of(results.get(0).get(), results.get(1).get());
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- walk-ins

    @Test
    void aWalkInIsSeenInTheFirstOpenSlotAndIsCheckedInAtOnce() throws Exception {
        worksAllDayToday(doctor);
        Instant before = Instant.now();
        String body = "{\"patientId\":\"" + grace.getId() + "\",\"providerId\":\"" + doctor + "\",\"reason\":\" Cough \"}";
        String json = send(desk, "/walk-in", body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("WALK_IN"))
                .andExpect(jsonPath("$.status").value("CHECKED_IN"))
                .andExpect(jsonPath("$.reason").value("Cough"))
                .andExpect(jsonPath("$.checkedInAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        Instant start = Instant.parse(JsonPath.read(json, "$.startsAt"));
        Instant end = Instant.parse(JsonPath.read(json, "$.endsAt"));
        assertThat(end).as("the slot has not finished yet").isAfter(before);
        assertThat(start).as("it is the current or next 5-minute slot, not one hours away").isBefore(before.plusSeconds(600));

        // another patient gets the following slot, not the same one
        String second = send(desk, "/walk-in", "{\"patientId\":\"" + peter.getId() + "\",\"providerId\":\"" + doctor + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JsonPath.read(second, "$.startsAt"))).isEqualTo(end);
    }

    @Test
    void aPatientWhoAlreadyHasAnAppointmentTodayIsToldToCheckThatOneIn() throws Exception {
        worksAllDayToday(doctor);
        appointment(grace, otherDoctor, today, "12:00");
        send(desk, "/walk-in", "{\"patientId\":\"" + grace.getId() + "\",\"providerId\":\"" + doctor + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_HAS_APPOINTMENT_TODAY"));

        // and a patient already waiting cannot be added twice
        send(desk, "/walk-in", "{\"patientId\":\"" + peter.getId() + "\",\"providerId\":\"" + doctor + "\"}").andExpect(status().isCreated());
        send(desk, "/walk-in", "{\"patientId\":\"" + peter.getId() + "\",\"providerId\":\"" + doctor + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_HAS_APPOINTMENT_TODAY"));
    }

    @Test
    void aWalkInIsRefusedWhenTheProviderHasNothingLeftTodayOrIsNotAvailable() throws Exception {
        // no working hours today at all
        send(desk, "/walk-in", "{\"patientId\":\"" + grace.getId() + "\",\"providerId\":\"" + doctor + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_SLOT_TODAY"));

        send(desk, "/walk-in", "{\"patientId\":\"" + UUID.randomUUID() + "\",\"providerId\":\"" + doctor + "\"}").andExpect(status().isNotFound());
        send(desk, "/walk-in", "{\"patientId\":\"" + grace.getId() + "\",\"providerId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isNotFound());
        Patient archived = patient("Old", "Record");
        archived.archive(null, "Duplicate");
        patients.saveAndFlush(archived);
        worksAllDayToday(doctor);
        send(desk, "/walk-in", "{\"patientId\":\"" + archived.getId() + "\",\"providerId\":\"" + doctor + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PATIENT_ARCHIVED"));
    }

    // ---- the day queue

    @Test
    void theQueueListsWaitingPatientsByArrivalThenExpectedOnesByTimeThenTheRest() throws Exception {
        appointment(grace, doctor, today, "15:00");                          // expected, latest
        Appointment early = appointment(peter, doctor, today, "09:00");       // arrives second
        Appointment first = appointment(mary, otherDoctor, today, "11:00");   // arrives first, though booked later
        Appointment other = appointment(patient("Sam", "Okot"), doctor, today, "10:00"); // will be cancelled
        appointment(patient("Lucy", "Auma"), doctor, today, "08:00");          // expected, earliest

        checkIn(first).andExpect(status().isOk());
        Thread.sleep(15); // arrival order must not depend on the clock ticking between two requests
        checkIn(early).andExpect(status().isOk());
        send(desk, "/" + other.getId() + "/cancel", "{\"version\":0,\"reason\":\"Called\"}").andExpect(status().isOk());

        String json = queue("").andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andReturn().getResponse().getContentAsString();
        List<String> names = JsonPath.read(json, "$.entries[*].patient.fullName");
        assertThat(names).containsExactly("Mary Nakato", "Peter Okello", "Lucy Auma", "Grace Akello", "Sam Okot");
        // waiting (Mary, Peter), then expected by time (Lucy 08:00, Grace 15:00), then cancelled (Sam)
        assertThat((Integer) JsonPath.read(json, "$.counts.CHECKED_IN")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(json, "$.counts.SCHEDULED")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(json, "$.counts.CANCELLED")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(json, "$.counts.NO_SHOW")).isZero();
        assertThat((Integer) JsonPath.read(json, "$.counts.COMPLETED")).isZero();
    }

    @Test
    void theQueueCanBeFilteredAndOnlyShowsTheRequestedClinicDay() throws Exception {
        appointment(grace, doctor, today, "09:00");
        appointment(peter, otherDoctor, today, "09:00");
        appointment(mary, doctor, today.plusDays(1), "09:00");
        appointment(patient("Night", "Owl"), doctor, today, "00:30"); // 21:30 UTC the day before, but clinic day = today

        queue("?providerId=" + doctor).andExpect(jsonPath("$.entries.length()").value(2));
        queue("?status=CHECKED_IN").andExpect(jsonPath("$.entries.length()").value(0));
        queue("?date=" + today.plusDays(1)).andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].patient.fullName").value("Mary Nakato"));
        queue("?date=" + today.plusDays(30)).andExpect(jsonPath("$.entries.length()").value(0))
                .andExpect(jsonPath("$.counts.SCHEDULED").value(0));
        queue("?status=BOGUS").andExpect(status().isBadRequest());
        queue("?date=tomorrow").andExpect(status().isBadRequest());
    }

    @Test
    void listingAndCheckInsAreAuditedWithoutNames() throws Exception {
        Appointment a = appointment(grace, doctor, today, "12:00");
        checkIn(a).andExpect(status().isOk());
        queue("?providerId=" + doctor).andExpect(status().isOk());
        worksAllDayToday(otherDoctor);
        send(desk, "/walk-in", "{\"patientId\":\"" + peter.getId() + "\",\"providerId\":\"" + otherDoctor + "\"}").andExpect(status().isCreated());

        // the audit table is append-only, so rows from earlier tests stay: look only at this test's user
        UUID me = users.findByEmail("desk@clinic.test").orElseThrow().getId();
        List<String> actions = jdbc.sql("select action from audit_log where actor_id = ? and action in ('APPOINTMENT_CHECKED_IN','APPOINTMENTS_LISTED','WALK_IN_ADDED') order by occurred_at")
                .param(me).query(String.class).list();
        assertThat(actions).containsExactly("APPOINTMENT_CHECKED_IN", "APPOINTMENTS_LISTED", "WALK_IN_ADDED");
        String listed = jdbc.sql("select details::text from audit_log where actor_id = ? and action = 'APPOINTMENTS_LISTED'").param(me).query(String.class).single();
        assertThat(listed).contains("date,provider").contains("\"1\"");
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Akello%' or details::text like '%Okello%'")
                .query(Long.class).single()).isZero();
    }

    // ---- permissions

    @Test
    void whoMayCheckInAddWalkInsAndSeeTheQueue() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        activeUser(userService, "doc3@clinic.test", "DOCTOR");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        String admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        String doc = bearer(mvc, "doc3@clinic.test", PASSWORD);
        String any = UUID.randomUUID().toString();

        for (String path : List.of("/walk-in", "/" + any + "/check-in")) {
            send(doc, path, "{}").andExpect(status().isForbidden());
            send(admin, path, "{}").andExpect(status().isForbidden());
            send(nurse, path, "{}").andExpect(status().isBadRequest()); // allowed in, empty body rejected
            send(desk, path, "{}").andExpect(status().isBadRequest());
            mvc.perform(post("/api/v1/appointments" + path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
        for (String auth : List.of(desk, nurse, admin, doc)) {
            mvc.perform(get("/api/v1/appointments").header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/appointments")).andExpect(status().isUnauthorized());
    }
}
