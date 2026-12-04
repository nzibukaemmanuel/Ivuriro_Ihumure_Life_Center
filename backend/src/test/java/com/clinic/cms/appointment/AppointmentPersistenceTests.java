package com.clinic.cms.appointment;

import static com.clinic.cms.support.AuthTestSupport.activeUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.clinic.cms.TestcontainersConfiguration;
import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
import com.clinic.cms.appointment.domain.AppointmentStatus;
import com.clinic.cms.appointment.domain.ProviderTimeOff;
import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.patient.domain.Patient;
import com.clinic.cms.patient.domain.PatientDetails;
import com.clinic.cms.patient.domain.Sex;
import com.clinic.cms.patient.infrastructure.PatientRepository;
import com.clinic.cms.user.application.UserService;
import com.clinic.cms.user.domain.Permission;
import com.clinic.cms.user.domain.Role;
import com.clinic.cms.user.infrastructure.RoleRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class AppointmentPersistenceTests {

    private static final Instant NINE = Instant.parse("2026-12-07T06:00:00Z"); // 09:00 in Kampala
    private static Instant plusMinutes(Instant t, int m) {
        return t.plusSeconds(m * 60L);
    }

    @Autowired AppointmentRepository appointments;
    @Autowired ProviderWorkingHoursRepository hours;
    @Autowired ProviderTimeOffRepository timeOff;
    @Autowired PatientRepository patients;
    @Autowired UserService userService;
    @Autowired RoleRepository roles;

    private UUID doctor;
    private UUID otherDoctor;
    private Patient grace;
    private Patient peter;

    @BeforeEach
    void setUp() {
        doctor = activeUser(userService, "doc1@clinic.test", "DOCTOR").getId();
        otherDoctor = activeUser(userService, "doc2@clinic.test", "DOCTOR").getId();
        grace = patient("Grace", "Akello");
        peter = patient("Peter", "Okello");
    }

    private Patient patient(String first, String last) {
        return patients.saveAndFlush(new Patient(new PatientDetails(first, last, null, Sex.FEMALE,
                LocalDate.of(1990, 5, 17), false, null, null, null, null, null, null, null, null, null, null), null));
    }

    private Appointment book(Patient p, UUID provider, Instant start, int minutes) {
        return appointments.saveAndFlush(new Appointment(p.getId(), provider, start, plusMinutes(start, minutes),
                AppointmentSource.BOOKED, "  Check-up ", null));
    }

    @Test
    void anAppointmentStartsScheduledWithTrimmedReasonAndDatabaseTimestamps() {
        Appointment a = book(grace, doctor, NINE, 30);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.SCHEDULED);
        assertThat(a.getReason()).isEqualTo("Check-up");
        assertThat(a.getCreatedAt()).isNotNull();
        assertThat(a.getVersion()).isZero();
    }

    @Test
    void sameProviderCannotBeBookedTwiceForOverlappingTimes() {
        book(grace, doctor, NINE, 30);
        assertThatThrownBy(() -> book(peter, doctor, plusMinutes(NINE, 15), 30))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("excl_appt_provider");
    }

    @Test
    void backToBackAppointmentsAreFine() {
        book(grace, doctor, NINE, 30);
        book(peter, doctor, plusMinutes(NINE, 30), 30); // starts exactly when the first ends
        assertThat(appointments.count()).isEqualTo(2);
    }

    @Test
    void differentProvidersCanSeeDifferentPatientsAtTheSameTime() {
        book(grace, doctor, NINE, 30);
        book(peter, otherDoctor, NINE, 30);
        assertThat(appointments.count()).isEqualTo(2);
    }

    @Test
    void aPatientCannotBeInTwoPlacesAtOnce() {
        book(grace, doctor, NINE, 30);
        assertThatThrownBy(() -> book(grace, otherDoctor, plusMinutes(NINE, 10), 30))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("excl_appt_patient");
    }

    @Test
    void aCancelledAppointmentFreesTheSlot() {
        Appointment first = book(grace, doctor, NINE, 30);
        first.cancel("Patient called to cancel", null);
        appointments.saveAndFlush(first);

        book(peter, doctor, NINE, 30);
        assertThat(appointments.count()).isEqualTo(2);
    }

    @Test
    void aCancellationMustCarryAReason() {
        Appointment a = book(grace, doctor, NINE, 30);
        a.cancel(null, null);
        assertThatThrownBy(() -> appointments.saveAndFlush(a))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_appt_cancel");
    }

    @Test
    void workingHoursMustHoldWholeSlotsAndBlocksMustNotOverlap() {
        hours.saveAndFlush(new ProviderWorkingHours(doctor, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(12, 0), 30, null));
        hours.saveAndFlush(new ProviderWorkingHours(doctor, DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(17, 0), 30, null));
        hours.saveAndFlush(new ProviderWorkingHours(otherDoctor, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(12, 0), 20, null));

        // 08:00-12:00 is 240 minutes: not a whole number of 25-minute slots
        assertThatThrownBy(() -> hours.saveAndFlush(
                new ProviderWorkingHours(doctor, DayOfWeek.TUESDAY, LocalTime.of(8, 0), LocalTime.of(12, 0), 25, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_hours_whole_slots");
    }

    @Test
    void overlappingWorkingBlocksForOneProviderAreRefused() {
        hours.saveAndFlush(new ProviderWorkingHours(doctor, DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(12, 0), 30, null));
        assertThatThrownBy(() -> hours.saveAndFlush(
                new ProviderWorkingHours(doctor, DayOfWeek.MONDAY, LocalTime.of(11, 0), LocalTime.of(13, 0), 30, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("excl_hours_overlap");
    }

    @Test
    void timeOffMustEndAfterItStarts() {
        timeOff.saveAndFlush(new ProviderTimeOff(doctor, NINE, plusMinutes(NINE, 600), "  Training ", null));
        assertThat(timeOff.findAll()).singleElement().extracting(ProviderTimeOff::getReason).isEqualTo("Training");

        assertThatThrownBy(() -> timeOff.saveAndFlush(new ProviderTimeOff(doctor, NINE, NINE, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_time_off_range");
    }

    @Test
    void migrationGrantsLeastPrivilegeAppointmentPermissions() {
        assertThat(permissionsOf("ADMINISTRATOR")).contains("SCHEDULE_READ", "SCHEDULE_WRITE", "APPOINTMENT_READ")
                .doesNotContain("APPOINTMENT_WRITE", "APPOINTMENT_CHECKIN");
        assertThat(permissionsOf("RECEPTIONIST")).contains("SCHEDULE_READ", "APPOINTMENT_READ", "APPOINTMENT_WRITE", "APPOINTMENT_CHECKIN")
                .doesNotContain("SCHEDULE_WRITE");
        assertThat(permissionsOf("NURSE")).contains("SCHEDULE_READ", "APPOINTMENT_READ", "APPOINTMENT_CHECKIN")
                .doesNotContain("APPOINTMENT_WRITE", "SCHEDULE_WRITE");
        assertThat(permissionsOf("DOCTOR")).contains("SCHEDULE_READ", "APPOINTMENT_READ", "APPOINTMENT_WRITE")
                .doesNotContain("APPOINTMENT_CHECKIN", "SCHEDULE_WRITE");
    }

    private Set<String> permissionsOf(String role) {
        Role r = roles.findByCode(role).orElseThrow();
        return r.getPermissions().stream().map(Permission::getCode).collect(Collectors.toSet());
    }
}
