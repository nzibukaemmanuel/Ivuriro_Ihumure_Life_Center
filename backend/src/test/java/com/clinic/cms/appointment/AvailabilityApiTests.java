package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.PASSWORD;
import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static com.clinic.cms.support.AuthTestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.application.AvailabilityService;
import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
import com.clinic.cms.appointment.domain.ClinicTime;
import com.clinic.cms.appointment.domain.ProviderTimeOff;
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
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AvailabilityApiTests {

    @Autowired MockMvc mvc;
    @Autowired UserService userService;
    @Autowired UserRepository users;
    @Autowired RefreshTokenRepository tokens;
    @Autowired PatientRepository patients;
    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired ProviderTimeOffRepository timeOff;
    @Autowired AvailabilityService availability;

    private String desk;
    private UUID doctor;
    private Patient patient;
    /** A Monday at least a week away in clinic time, so "not in the past" never interferes. */
    private LocalDate monday;

    @BeforeEach
    void setUp() throws Exception {
        activeUser(userService, "desk@clinic.test", "RECEPTIONIST");
        doctor = activeUser(userService, "doc@clinic.test", "DOCTOR").getId();
        desk = bearer(mvc, "desk@clinic.test", PASSWORD);
        patient = patients.saveAndFlush(new Patient(new PatientDetails("Grace", "Akello", null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
        monday = LocalDate.now(ClinicTime.ZONE).plusDays(7).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        hours.saveAndFlush(new ProviderWorkingHours(doctor, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(10, 0), 30, null));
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

    private ResultActions query(String auth, UUID provider, String from, String to) throws Exception {
        return mvc.perform(get("/api/v1/providers/" + provider + "/availability")
                .param("from", from).param("to", to).header(HttpHeaders.AUTHORIZATION, auth));
    }

    private Instant at(String time) {
        return monday.atTime(LocalTime.parse(time)).atZone(ClinicTime.ZONE).toInstant();
    }

    @Test
    void listsEveryDayInTheRangeWithTheFreeSlotsAsUtcInstants() throws Exception {
        query(desk, doctor, monday.toString(), monday.plusDays(1).toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider.fullName").value("Test DOCTOR"))
                .andExpect(jsonPath("$.days.length()").value(2))
                .andExpect(jsonPath("$.days[0].date").value(monday.toString()))
                .andExpect(jsonPath("$.days[0].slots.length()").value(4))
                .andExpect(jsonPath("$.days[0].slots[0].start").value(at("08:00").toString()))
                .andExpect(jsonPath("$.days[0].slots[3].end").value(at("10:00").toString()))
                .andExpect(jsonPath("$.days[1].slots.length()").value(0));
    }

    @Test
    void aBookedSlotDisappearsButACancelledOneComesBack() throws Exception {
        Appointment kept = appointments.saveAndFlush(new Appointment(patient.getId(), doctor, at("08:30"), at("09:00"),
                AppointmentSource.BOOKED, null, null));
        query(desk, doctor, monday.toString(), monday.toString())
                .andExpect(jsonPath("$.days[0].slots.length()").value(3));

        kept.cancel("Patient called", null);
        appointments.saveAndFlush(kept);
        query(desk, doctor, monday.toString(), monday.toString())
                .andExpect(jsonPath("$.days[0].slots.length()").value(4));
    }

    @Test
    void timeOffRemovesTheSlotsItTouches() throws Exception {
        timeOff.saveAndFlush(new ProviderTimeOff(doctor, at("08:45"), at("09:15"), "Meeting", null));
        query(desk, doctor, monday.toString(), monday.toString())
                .andExpect(jsonPath("$.days[0].slots.length()").value(2))
                .andExpect(jsonPath("$.days[0].slots[0].start").value(at("08:00").toString()))
                .andExpect(jsonPath("$.days[0].slots[1].start").value(at("09:30").toString()));
    }

    @Test
    void daysInThePastOfferNothing() throws Exception {
        LocalDate lastMonday = LocalDate.now(ClinicTime.ZONE).minusDays(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        query(desk, doctor, lastMonday.toString(), lastMonday.toString())
                .andExpect(jsonPath("$.days[0].slots.length()").value(0));
    }

    @Test
    void aDeactivatedProviderOffersNothing() throws Exception {
        User d = users.findById(doctor).orElseThrow();
        d.deactivate();
        users.save(d);
        query(desk, doctor, monday.toString(), monday.toString())
                .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].slots.length()").value(0));
    }

    @Test
    void badRangesAndUnknownProvidersGetClearErrors() throws Exception {
        query(desk, doctor, monday.toString(), monday.minusDays(1).toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("to"));
        query(desk, doctor, monday.toString(), monday.plusDays(31).toString()).andExpect(status().isBadRequest());
        query(desk, doctor, monday.toString(), monday.plusDays(30).toString()).andExpect(status().isOk()); // 31 days is the limit
        query(desk, doctor, "not-a-date", monday.toString()).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/providers/" + doctor + "/availability").param("from", monday.toString())
                .header(HttpHeaders.AUTHORIZATION, desk)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("to"));
        query(desk, UUID.randomUUID(), monday.toString(), monday.toString()).andExpect(status().isNotFound());
    }

    @Test
    void needsSignInAndSchedulePermission() throws Exception {
        mvc.perform(get("/api/v1/providers/" + doctor + "/availability").param("from", monday.toString())
                .param("to", monday.toString())).andExpect(status().isUnauthorized());
    }

    @Test
    void bookingCanAskWhetherAnExactStartIsFree() {
        assertThat(availability.findFreeSlot(doctor, at("08:30"))).isPresent();
        assertThat(availability.findFreeSlot(doctor, at("08:40"))).as("not on a slot boundary").isEmpty();
        assertThat(availability.findFreeSlot(doctor, at("10:00"))).as("after closing").isEmpty();
        assertThat(availability.findFreeSlot(doctor, at("08:30").plusSeconds(7 * 24 * 3600 + 86400))).as("a Tuesday").isEmpty();
    }
}
