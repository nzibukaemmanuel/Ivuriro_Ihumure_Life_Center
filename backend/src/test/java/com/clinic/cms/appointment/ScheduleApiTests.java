package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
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
class ScheduleApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired ProviderTimeOffRepository timeOff;
    @Autowired JdbcClient jdbc;

    private String admin;
    private String desk;
    private UUID doctor;
    private UUID nurse;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "admin@clinic.test", "ADMINISTRATOR");
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        doctor = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        nurse = activeUser(userService, "nurse@clinic.test", "NURSE").getId();
        admin = bearer(mvc, "admin@clinic.test", PASSWORD);
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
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

    private static final String WEEKDAY_HOURS = """
            {"blocks":[
              {"day":"MONDAY","start":"08:00","end":"12:00","slotMinutes":30},
              {"day":"MONDAY","start":"14:00","end":"17:00","slotMinutes":30},
              {"day":"TUESDAY","start":"08:00","end":"12:00","slotMinutes":20}]}""";

    private ResultActions putHours(String auth, UUID provider, String json) throws Exception {
        return mvc.perform(put("/api/v1/providers/" + provider + "/working-hours")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions postTimeOff(String auth, UUID provider, String json) throws Exception {
        return mvc.perform(post("/api/v1/providers/" + provider + "/time-off")
                .header(HttpHeaders.AUTHORIZATION, auth).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String timeOffJson(Instant from, Instant to, String reason) {
        return "{\"startsAt\":\"" + from + "\",\"endsAt\":\"" + to + "\",\"reason\":" + (reason == null ? "null" : "\"" + reason + "\"") + "}";
    }

    @Test
    void providersAreActiveDoctorsOnly() throws Exception {
        UUID retired = activeUser(userService, "old@clinic.test", "DOCTOR").getId();
        User u = users.findById(retired).orElseThrow();
        u.deactivate();
        users.save(u);

        mvc.perform(get("/api/v1/providers").header(HttpHeaders.AUTHORIZATION, desk))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(doctor.toString()))
                .andExpect(jsonPath("$[0].fullName").value("Test DOCTOR"));
    }

    @Test
    void administratorSetsTheWeeklyHoursAndEveryoneWithScheduleReadSeesThem() throws Exception {
        putHours(admin, doctor, WEEKDAY_HOURS).andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(3))
                .andExpect(jsonPath("$.workingHours[0].day").value("MONDAY"))
                .andExpect(jsonPath("$.workingHours[0].start").value("08:00"))
                .andExpect(jsonPath("$.workingHours[1].start").value("14:00"))
                .andExpect(jsonPath("$.workingHours[2].day").value("TUESDAY"))
                .andExpect(jsonPath("$.workingHours[2].slotMinutes").value(20));

        mvc.perform(get("/api/v1/providers/" + doctor + "/schedule").header(HttpHeaders.AUTHORIZATION, desk))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider.fullName").value("Test DOCTOR"))
                .andExpect(jsonPath("$.workingHours.length()").value(3));
    }

    @Test
    void savingAgainReplacesTheWholeScheduleAndAnEmptyListClearsIt() throws Exception {
        putHours(admin, doctor, WEEKDAY_HOURS).andExpect(status().isOk());
        putHours(admin, doctor, "{\"blocks\":[{\"day\":\"FRIDAY\",\"start\":\"09:00\",\"end\":\"10:00\",\"slotMinutes\":15}]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(1))
                .andExpect(jsonPath("$.workingHours[0].day").value("FRIDAY"));
        putHours(admin, doctor, "{\"blocks\":[]}").andExpect(status().isOk())
                .andExpect(jsonPath("$.workingHours.length()").value(0));
    }

    @Test
    void badHoursAreRejectedWithTheFieldThatIsWrongAndNothingIsSaved() throws Exception {
        putHours(admin, doctor, WEEKDAY_HOURS).andExpect(status().isOk());

        String bad = """
                {"blocks":[
                  {"day":"FUNDAY","start":"08:00","end":"12:00","slotMinutes":30},
                  {"day":"MONDAY","start":"8am","end":"12:00","slotMinutes":30},
                  {"day":"MONDAY","start":"12:00","end":"11:00","slotMinutes":30},
                  {"day":"MONDAY","start":"08:00","end":"12:00","slotMinutes":25},
                  {"day":"MONDAY","start":"08:00","end":"09:00","slotMinutes":2},
                  {"day":"WEDNESDAY","start":"08:00","end":"12:00"}]}""";
        String body = putHours(admin, doctor, bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andReturn().getResponse().getContentAsString();
        java.util.List<String> fields = JsonPath.read(body, "$.violations[*].field");
        assertThat(fields).contains("blocks[0].day", "blocks[1].start", "blocks[2].end", "blocks[3].end",
                "blocks[4].slotMinutes", "blocks[5].slotMinutes");

        mvc.perform(get("/api/v1/providers/" + doctor + "/schedule").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(jsonPath("$.workingHours.length()").value(3)); // the old schedule is untouched
    }

    @Test
    void blocksThatOverlapOnTheSameDayAreRefusedButTheSameTimesOnDifferentDaysAreFine() throws Exception {
        putHours(admin, doctor, """
                {"blocks":[
                  {"day":"MONDAY","start":"08:00","end":"12:00","slotMinutes":30},
                  {"day":"MONDAY","start":"11:30","end":"13:30","slotMinutes":30}]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("blocks[1].start"));

        putHours(admin, doctor, """
                {"blocks":[
                  {"day":"MONDAY","start":"08:00","end":"12:00","slotMinutes":30},
                  {"day":"TUESDAY","start":"08:00","end":"12:00","slotMinutes":30},
                  {"day":"MONDAY","start":"12:00","end":"13:00","slotMinutes":30}]}""").andExpect(status().isOk());
    }

    @Test
    void onlyActiveDoctorsHaveSchedules() throws Exception {
        putHours(admin, nurse, WEEKDAY_HOURS).andExpect(status().isNotFound());
        putHours(admin, UUID.randomUUID(), WEEKDAY_HOURS).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/providers/" + nurse + "/schedule").header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());

        User d = users.findById(doctor).orElseThrow();
        d.deactivate();
        users.save(d);
        putHours(admin, doctor, WEEKDAY_HOURS).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROVIDER_INACTIVE"));
    }

    @Test
    void timeOffIsListedUntilItEndsAndCanBeRemoved() throws Exception {
        Instant from = Instant.now().plus(2, ChronoUnit.DAYS);
        String created = postTimeOff(admin, doctor, timeOffJson(from, from.plus(3, ChronoUnit.DAYS), "Training course"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.affectedAppointments").value(0))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");

        mvc.perform(get("/api/v1/providers/" + doctor + "/schedule").header(HttpHeaders.AUTHORIZATION, desk))
                .andExpect(jsonPath("$.timeOff.length()").value(1))
                .andExpect(jsonPath("$.timeOff[0].reason").value("Training course"));

        mvc.perform(delete("/api/v1/providers/" + doctor + "/time-off/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/providers/" + doctor + "/time-off/" + id).header(HttpHeaders.AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/providers/" + doctor + "/schedule").header(HttpHeaders.AUTHORIZATION, desk))
                .andExpect(jsonPath("$.timeOff.length()").value(0));
    }

    @Test
    void timeOffInThePastOrBackwardsIsRefused() throws Exception {
        Instant now = Instant.now();
        postTimeOff(admin, doctor, timeOffJson(now.minus(3, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("endsAt"));
        postTimeOff(admin, doctor, timeOffJson(now.plus(3, ChronoUnit.DAYS), now.plus(1, ChronoUnit.DAYS), null))
                .andExpect(status().isBadRequest());
        postTimeOff(admin, doctor, timeOffJson(now.plus(1, ChronoUnit.DAYS), now.plus(500, ChronoUnit.DAYS), null))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addingTimeOffTellsYouHowManyBookedAppointmentsItClashesWithButCancelsNothing() throws Exception {
        Patient p = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
        Instant at = Instant.now().plus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        appointments.saveAndFlush(new Appointment(p.getId(), doctor, at, at.plus(30, ChronoUnit.MINUTES),
                AppointmentSource.BOOKED, null, null));

        postTimeOff(admin, doctor, timeOffJson(at.minus(1, ChronoUnit.HOURS), at.plus(2, ChronoUnit.HOURS), "Leave"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.affectedAppointments").value(1));
        assertThat(appointments.findAll()).singleElement().extracting(a -> a.getStatus().name()).isEqualTo("SCHEDULED");
    }

    @Test
    void scheduleChangesAreAuditedWithoutFreeText() throws Exception {
        putHours(admin, doctor, WEEKDAY_HOURS).andExpect(status().isOk());
        Instant from = Instant.now().plus(2, ChronoUnit.DAYS);
        postTimeOff(admin, doctor, timeOffJson(from, from.plus(1, ChronoUnit.DAYS), "Confidential family matter"))
                .andExpect(status().isCreated());

        var actions = jdbc.sql("select action from audit_log where entity_id = ? order by occurred_at")
                .param(doctor).query(String.class).list();
        assertThat(actions).containsExactly("WORKING_HOURS_REPLACED", "TIME_OFF_ADDED");
        assertThat(jdbc.sql("select count(*) from audit_log where details::text like '%Confidential%'")
                .query(Long.class).single()).isZero();
    }

    @Test
    void permissionsPerRoleForEveryScheduleEndpoint() throws Exception {
        activeUser(userService, "nurse2@clinic.test", "NURSE");
        activeUser(userService, "doc2@clinic.test", "DOCTOR");
        String nurseAuth = bearer(mvc, "nurse2@clinic.test", PASSWORD);
        String doctorAuth = bearer(mvc, "doc2@clinic.test", PASSWORD);
        String id = doctor.toString();
        String any = UUID.randomUUID().toString();

        record Call(HttpMethod method, String path, boolean readOnlyRolesAllowed) { }
        Call[] calls = {
            new Call(HttpMethod.GET, "/api/v1/providers", true),
            new Call(HttpMethod.GET, "/api/v1/providers/" + id + "/schedule", true),
            new Call(HttpMethod.PUT, "/api/v1/providers/" + id + "/working-hours", false),
            new Call(HttpMethod.POST, "/api/v1/providers/" + id + "/time-off", false),
            new Call(HttpMethod.DELETE, "/api/v1/providers/" + id + "/time-off/" + any, false),
        };
        for (Call c : calls) {
            for (String auth : new String[] {desk, nurseAuth, doctorAuth}) {
                int s = mvc.perform(request(c.method(), c.path()).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
                assertThat(s == 403).as("%s %s answered %d", c.method(), c.path(), s).isEqualTo(!c.readOnlyRolesAllowed());
            }
            int anon = mvc.perform(request(c.method(), c.path()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andReturn().getResponse().getStatus();
            assertThat(anon).as("%s %s without a token", c.method(), c.path()).isEqualTo(401);
        }
    }
}
