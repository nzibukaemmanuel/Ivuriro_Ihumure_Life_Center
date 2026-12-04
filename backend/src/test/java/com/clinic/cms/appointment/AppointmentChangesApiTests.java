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
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AppointmentChangesApiTests {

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

    private Instant at(String time) {
        return monday.atTime(LocalTime.parse(time)).atZone(ClinicTime.ZONE).toInstant();
    }

    /** Books through the API and returns the response JSON. */
    private String booked(Patient p, UUID provider, String time) throws Exception {
        return mvc.perform(post("/api/v1/appointments").header(HttpHeaders.AUTHORIZATION, desk)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"" + p.getId() + "\",\"providerId\":\"" + provider + "\",\"startsAt\":\"" + at(time) + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private static String id(String json) {
        return JsonPath.read(json, "$.id");
    }

    private static long version(String json) {
        return ((Number) JsonPath.read(json, "$.version")).longValue();
    }

    private ResultActions act(String auth, String id, String action, String json) throws Exception {
        return mvc.perform(post("/api/v1/appointments/" + id + "/" + action).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions reschedule(String id, long version, String time) throws Exception {
        return act(desk, id, "reschedule", "{\"version\":" + version + ",\"startsAt\":\"" + at(time) + "\"}");
    }

    private ResultActions cancel(String id, long version, String reason) throws Exception {
        return act(desk, id, "cancel", "{\"version\":" + version + ",\"reason\":\"" + reason + "\"}");
    }

    private int freeSlotsOnMonday(UUID provider) throws Exception {
        String json = mvc.perform(get("/api/v1/providers/" + provider + "/availability")
                .param("from", monday.toString()).param("to", monday.toString())
                .header(HttpHeaders.AUTHORIZATION, desk)).andReturn().getResponse().getContentAsString();
        return ((List<?>) JsonPath.read(json, "$.days[0].slots")).size();
    }

    // ---- reschedule

    @Test
    void movingAnAppointmentFreesTheOldSlotAndTakesTheNewOne() throws Exception {
        String a = booked(grace, doctor, "08:30");
        assertThat(freeSlotsOnMonday(doctor)).isEqualTo(3);

        reschedule(id(a), version(a), "09:30").andExpect(status().isOk())
                .andExpect(jsonPath("$.startsAt").value(at("09:30").toString()))
                .andExpect(jsonPath("$.endsAt").value(at("10:00").toString()))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.version").value(version(a) + 1));
        assertThat(freeSlotsOnMonday(doctor)).isEqualTo(3); // 08:30 is free again, 09:30 is taken
        booked(peter, doctor, "08:30"); // proves the old slot really is bookable
    }

    @Test
    void anAppointmentCanMoveToAnotherProvider() throws Exception {
        String a = booked(grace, doctor, "08:30");
        act(desk, id(a), "reschedule", "{\"version\":" + version(a) + ",\"providerId\":\"" + otherDoctor + "\",\"startsAt\":\"" + at("08:30") + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.provider.id").value(otherDoctor.toString()));
        assertThat(freeSlotsOnMonday(doctor)).isEqualTo(4);
        assertThat(freeSlotsOnMonday(otherDoctor)).isEqualTo(3);
    }

    @Test
    void reschedulingRefusesTakenSlotsOffGridTimesAndNoOps() throws Exception {
        String a = booked(grace, doctor, "08:30");
        booked(peter, doctor, "09:00");

        reschedule(id(a), version(a), "09:00").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        reschedule(id(a), version(a), "08:40").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        reschedule(id(a), version(a), "08:30").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_CHANGE"));
    }

    @Test
    void movingCannotMakeThePatientBeInTwoPlaces() throws Exception {
        String first = booked(grace, doctor, "08:30");
        booked(grace, otherDoctor, "09:00");
        reschedule(id(first), version(first), "09:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PATIENT_ALREADY_BOOKED"));
    }

    @Test
    void anAppointmentThatHasAlreadyStartedCannotBeMoved() throws Exception {
        Appointment past = appointments.saveAndFlush(new Appointment(grace.getId(), doctor,
                Instant.now().minus(2, ChronoUnit.HOURS), Instant.now().minus(90, ChronoUnit.MINUTES), AppointmentSource.BOOKED, null, null));
        reschedule(past.getId().toString(), past.getVersion(), "08:30").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
    }

    // ---- cancel

    @Test
    void cancellingNeedsAReasonAndFreesTheSlot() throws Exception {
        String a = booked(grace, doctor, "08:30");
        act(desk, id(a), "cancel", "{\"version\":" + version(a) + "}").andExpect(status().isBadRequest());
        act(desk, id(a), "cancel", "{\"version\":" + version(a) + ",\"reason\":\"   \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("reason"));
        assertThat(freeSlotsOnMonday(doctor)).isEqualTo(3);

        cancel(id(a), version(a), "Patient called to cancel").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(freeSlotsOnMonday(doctor)).isEqualTo(4);
        booked(peter, doctor, "08:30");
    }

    @Test
    void aCancelledAppointmentCannotBeCancelledOrMovedAgain() throws Exception {
        String a = booked(grace, doctor, "08:30");
        String cancelled = cancel(id(a), version(a), "Moved away").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        cancel(id(a), version(cancelled), "Again").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_SCHEDULED"));
        reschedule(id(a), version(cancelled), "09:00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_SCHEDULED"));
    }

    // ---- no-show

    @Test
    void noShowOnlyAfterTheTimeHasComeAndOnlyOnce() throws Exception {
        String future = booked(grace, doctor, "08:30");
        act(desk, id(future), "no-show", "{\"version\":" + version(future) + "}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_STARTED"));

        Appointment past = appointments.saveAndFlush(new Appointment(peter.getId(), doctor,
                Instant.now().minus(2, ChronoUnit.HOURS), Instant.now().minus(90, ChronoUnit.MINUTES), AppointmentSource.BOOKED, null, null));
        String done = act(desk, past.getId().toString(), "no-show", "{\"version\":" + past.getVersion() + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NO_SHOW")).andReturn().getResponse().getContentAsString();
        act(desk, past.getId().toString(), "no-show", "{\"version\":" + version(done) + "}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_SCHEDULED"));
    }

    // ---- concurrency and versions

    @Test
    void actingOnAStaleVersionIsRefusedSoNobodyOverwritesAnotherPersonsChange() throws Exception {
        String a = booked(grace, doctor, "08:30");
        reschedule(id(a), version(a), "09:00").andExpect(status().isOk());
        cancel(id(a), version(a), "Based on old screen").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_UPDATE"));
    }

    @Test
    void twoPeopleCancellingTheSameAppointmentTogetherGetOneSuccess() throws Exception {
        String a = booked(grace, doctor, "08:30");
        List<Integer> statuses = inParallel(2, i -> cancel(id(a), version(a), "Reason " + i).andReturn().getResponse());
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
    }

    @Test
    void twoAppointmentsMovedIntoTheSameFreeSlotTogetherGetOneWinner() throws Exception {
        String a = booked(grace, doctor, "08:30");
        String b = booked(peter, doctor, "09:00");
        List<String> ids = List.of(id(a), id(b));
        List<Long> versions = List.of(version(a), version(b));
        List<Integer> statuses = inParallel(2, i -> reschedule(ids.get(i), versions.get(i), "09:30").andReturn().getResponse());
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(appointments.findAll().stream().filter(x -> x.getStartsAt().equals(at("09:30"))).count()).isEqualTo(1);
    }

    @FunctionalInterface
    private interface Call {
        MockHttpServletResponse run(int i) throws Exception;
    }

    private List<Integer> inParallel(int n, Call call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    go.await();
                    return call.run(index).getStatus();
                }));
            }
            go.countDown();
            List<Integer> statuses = new java.util.ArrayList<>();
            for (Future<Integer> f : futures) {
                statuses.add(f.get());
            }
            return statuses;
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- audit and permissions

    @Test
    void everyChangeIsAuditedAndTheCancellationReasonStaysOutOfTheLog() throws Exception {
        String a = booked(grace, doctor, "08:30");
        String moved = reschedule(id(a), version(a), "09:00").andReturn().getResponse().getContentAsString();
        cancel(id(a), version(moved), "Sensitive personal reason").andExpect(status().isOk());

        var actions = jdbc.sql("select action from audit_log where entity_id = ? order by occurred_at")
                .param(UUID.fromString(id(a))).query(String.class).list();
        assertThat(actions).containsExactly("APPOINTMENT_BOOKED", "APPOINTMENT_RESCHEDULED", "APPOINTMENT_CANCELLED");
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Sensitive%'").query(Long.class).single()).isZero();
    }

    @Test
    void whoMayDoWhat() throws Exception {
        activeUser(userService, "nurse@clinic.test", "NURSE");
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        activeUser(userService, "doc3@clinic.test", "DOCTOR");
        String nurse = bearer(mvc, "nurse@clinic.test", PASSWORD);
        String admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        String doc = bearer(mvc, "doc3@clinic.test", PASSWORD);
        String any = UUID.randomUUID().toString();

        // moving and cancelling: receptionists and doctors; nurses and administrators are refused before validation
        for (String action : List.of("reschedule", "cancel")) {
            act(nurse, any, action, "{}").andExpect(status().isForbidden());
            act(admin, any, action, "{}").andExpect(status().isForbidden());
            act(doc, any, action, "{}").andExpect(status().isBadRequest()); // allowed in, then the empty body is rejected
        }
        // no-show: receptionists and nurses (check-in staff); doctors and administrators are refused
        act(doc, any, "no-show", "{}").andExpect(status().isForbidden());
        act(admin, any, "no-show", "{}").andExpect(status().isForbidden());
        act(nurse, any, "no-show", "{}").andExpect(status().isBadRequest());

        for (String action : List.of("reschedule", "cancel", "no-show")) {
            mvc.perform(post("/api/v1/appointments/" + any + "/" + action).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isUnauthorized());
        }
        act(desk, any, "cancel", "{\"version\":0,\"reason\":\"x\"}").andExpect(status().isNotFound());
    }
}
