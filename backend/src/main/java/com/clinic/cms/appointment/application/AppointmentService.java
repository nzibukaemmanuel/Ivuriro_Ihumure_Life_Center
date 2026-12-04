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
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Booking and looking up appointments. */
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
        StaffMember provider = staff.findWithRole(providerId, ScheduleService.PROVIDER_ROLE)
                .orElseThrow(() -> new NotFoundException("Provider not found"));
        if (!provider.active()) {
            throw new BusinessRuleException("PROVIDER_INACTIVE", "This provider account is deactivated");
        }
        Slot slot = availability.findFreeSlot(providerId, startsAt).orElseThrow(() -> new BusinessRuleException(
                "SLOT_NOT_AVAILABLE", "That time is not available. Choose one of the free slots"));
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
        Appointment a = appointments.findById(id).orElseThrow(() -> new NotFoundException("Appointment not found"));
        PatientBrief patient = patients.find(a.getPatientId()).orElseThrow(() -> new NotFoundException("Patient not found"));
        StaffMember provider = staff.find(a.getProviderId()).orElseThrow(() -> new NotFoundException("Provider not found"));
        events.publishEvent(new AppointmentEvent.Viewed(actorId, id));
        return view(a, patient, provider);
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

    private static AppointmentView view(Appointment a, PatientBrief patient, StaffMember provider) {
        return new AppointmentView(a.getId(), new PatientRef(patient.id(), patient.patientNumber(), patient.fullName()),
                new ProviderView(provider.id(), provider.fullName()), a.getStartsAt(), a.getEndsAt(),
                a.getStatus().name(), a.getSource().name(), a.getReason(), a.getVersion());
    }
}
