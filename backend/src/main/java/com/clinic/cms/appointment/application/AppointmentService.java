package com.clinic.cms.appointment.application;

import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
import com.clinic.cms.appointment.domain.AppointmentStatus;
import com.clinic.cms.appointment.domain.Slot;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Booking, moving, cancelling and looking up appointments. */
@Service
@RequiredArgsConstructor
public class AppointmentService {

    private static final Set<AppointmentStatus> OCCUPYING = Set.of(
            AppointmentStatus.SCHEDULED, AppointmentStatus.CHECKED_IN, AppointmentStatus.COMPLETED);

    private final AppointmentRepository appointments;
    private final AvailabilityService availability;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /**
     * Books the slot that starts exactly at {@code startsAt}. The checks run in the order a person would want to
     * hear about them; the database constraints are the final referee if two people book at the same moment.
     */
    @Transactional
    public AppointmentView book(UUID actorId, UUID patientId, UUID providerId, Instant startsAt, String reason) {
        PatientBrief patient = patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        if (patient.archived()) {
            throw new BusinessRuleException("PATIENT_ARCHIVED", "Archived patients cannot be booked. Restore first");
        }
        StaffMember provider = activeProvider(providerId);
        Slot slot = freeSlot(providerId, startsAt);
        if (appointments.existsByPatientIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
                patientId, OCCUPYING, slot.end(), slot.start())) {
            throw patientBusy();
        }

        Appointment saved;
        try {
            saved = appointments.saveAndFlush(new Appointment(patientId, providerId, slot.start(), slot.end(),
                    AppointmentSource.BOOKED, reason, actorId));
        } catch (DataIntegrityViolationException e) {
            throw raced(e);
        }
        events.publishEvent(new AppointmentEvent.Booked(actorId, saved.getId(), patientId, providerId, slot.start()));
        return view(saved, patient, provider);
    }

    /** Opening an appointment shows who is coming, so it is recorded like opening a patient record. */
    @Transactional
    public AppointmentView get(UUID actorId, UUID id) {
        Appointment a = load(id);
        events.publishEvent(new AppointmentEvent.Viewed(actorId, id));
        return viewOf(a);
    }

    /**
     * Moves a not-yet-started appointment to another free slot, with the same or another provider.
     *
     * @param expectedVersion the version the caller last saw; a mismatch means someone else changed it meanwhile
     * @param newProviderId   null keeps the current provider
     */
    @Transactional
    public AppointmentView reschedule(UUID actorId, UUID id, long expectedVersion, UUID newProviderId, Instant newStart) {
        Appointment a = loadScheduled(id, expectedVersion);
        if (!a.getStartsAt().isAfter(clock.instant())) {
            throw new BusinessRuleException("APPOINTMENT_STARTED",
                    "This appointment time has passed. Mark it as a no-show or book a new one");
        }
        UUID providerId = newProviderId == null ? a.getProviderId() : newProviderId;
        if (providerId.equals(a.getProviderId()) && newStart.equals(a.getStartsAt())) {
            throw new BusinessRuleException("NO_CHANGE", "The appointment is already at that time");
        }
        activeProvider(providerId);
        Slot slot = freeSlot(providerId, newStart);
        if (appointments.existsByPatientIdAndIdNotAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
                a.getPatientId(), a.getId(), OCCUPYING, slot.end(), slot.start())) {
            throw patientBusy();
        }

        Instant from = a.getStartsAt();
        a.reschedule(providerId, slot.start(), slot.end(), actorId);
        try {
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            throw raced(e);
        }
        events.publishEvent(new AppointmentEvent.Rescheduled(actorId, id, providerId, from, slot.start()));
        return viewOf(a);
    }

    /** Cancels a scheduled appointment, freeing the slot. A reason is required and kept on the record. */
    @Transactional
    public AppointmentView cancel(UUID actorId, UUID id, long expectedVersion, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new com.clinic.cms.common.error.FieldValidationException(java.util.List.of(
                    new com.clinic.cms.common.api.ApiError.FieldViolation("reason", "A reason is required.")));
        }
        Appointment a = loadScheduled(id, expectedVersion);
        a.cancel(reason, actorId);
        appointments.saveAndFlush(a);
        events.publishEvent(new AppointmentEvent.Cancelled(actorId, id));
        return viewOf(a);
    }

    /** The patient did not come. Only possible once the appointment time has begun. */
    @Transactional
    public AppointmentView markNoShow(UUID actorId, UUID id, long expectedVersion) {
        Appointment a = loadScheduled(id, expectedVersion);
        if (a.getStartsAt().isAfter(clock.instant())) {
            throw new BusinessRuleException("APPOINTMENT_NOT_STARTED",
                    "The appointment time has not come yet, so it cannot be a no-show");
        }
        a.markNoShow(actorId);
        appointments.saveAndFlush(a);
        events.publishEvent(new AppointmentEvent.NoShow(actorId, id));
        return viewOf(a);
    }

    private Appointment load(UUID id) {
        return appointments.findById(id).orElseThrow(() -> new NotFoundException("Appointment not found"));
    }

    /** Loads an appointment that may still be changed: the caller saw its latest version and it has not been acted on. */
    private Appointment loadScheduled(UUID id, long expectedVersion) {
        Appointment a = load(id);
        if (a.getVersion() != expectedVersion) {
            throw new ObjectOptimisticLockingFailureException(Appointment.class, id);
        }
        if (a.getStatus() != AppointmentStatus.SCHEDULED) {
            throw new BusinessRuleException("APPOINTMENT_NOT_SCHEDULED",
                    "Only a scheduled appointment can be changed. This one is "
                            + a.getStatus().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        }
        return a;
    }

    private StaffMember activeProvider(UUID providerId) {
        StaffMember provider = staff.findWithRole(providerId, ScheduleService.PROVIDER_ROLE)
                .orElseThrow(() -> new NotFoundException("Provider not found"));
        if (!provider.active()) {
            throw new BusinessRuleException("PROVIDER_INACTIVE", "This provider account is deactivated");
        }
        return provider;
    }

    private Slot freeSlot(UUID providerId, Instant start) {
        return availability.findFreeSlot(providerId, start).orElseThrow(() -> new BusinessRuleException(
                "SLOT_NOT_AVAILABLE", "That time is not available. Choose one of the free slots"));
    }

    private static BusinessRuleException patientBusy() {
        return new BusinessRuleException("PATIENT_ALREADY_BOOKED",
                "This patient already has an appointment at that time");
    }

    /** Two requests passed the checks together; the database let only one through. Say which rule stopped this one. */
    private static BusinessRuleException raced(DataIntegrityViolationException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String message = t.getMessage();
            if (message != null && message.contains("excl_appt_patient")) {
                return patientBusy();
            }
            if (message != null && message.contains("excl_appt_provider")) {
                return new BusinessRuleException("SLOT_TAKEN", "That slot was just taken. Choose another time");
            }
        }
        throw e;
    }

    private AppointmentView viewOf(Appointment a) {
        PatientBrief patient = patients.find(a.getPatientId()).orElseThrow(() -> new NotFoundException("Patient not found"));
        StaffMember provider = staff.find(a.getProviderId()).orElseThrow(() -> new NotFoundException("Provider not found"));
        return view(a, patient, provider);
    }

    private static AppointmentView view(Appointment a, PatientBrief patient, StaffMember provider) {
        return new AppointmentView(a.getId(), new PatientRef(patient.id(), patient.patientNumber(), patient.fullName()),
                new ProviderView(provider.id(), provider.fullName()), a.getStartsAt(), a.getEndsAt(),
                a.getStatus().name(), a.getSource().name(), a.getReason(), a.getVersion());
    }
}
