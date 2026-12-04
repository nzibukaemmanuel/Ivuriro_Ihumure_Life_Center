package com.clinic.cms.appointment.application;

import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentSource;
import com.clinic.cms.appointment.domain.AppointmentStatus;
import com.clinic.cms.appointment.domain.Slot;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.domain.ClinicTime;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Booking, moving, cancelling and looking up appointments. */
@Service
@RequiredArgsConstructor
public class AppointmentService {

    private static final Set<AppointmentStatus> OCCUPYING = Set.of(
            AppointmentStatus.SCHEDULED, AppointmentStatus.CHECKED_IN, AppointmentStatus.COMPLETED);

    /** More appointments than this in one day is not a normal clinic day; the response says it was cut off. */
    static final int MAX_QUEUE = 500;
    private static final Map<AppointmentStatus, Integer> DESK_GROUP = new EnumMap<>(Map.of(
            AppointmentStatus.CHECKED_IN, 0, AppointmentStatus.SCHEDULED, 1, AppointmentStatus.COMPLETED, 2,
            AppointmentStatus.NO_SHOW, 3, AppointmentStatus.CANCELLED, 4));
    /** Waiting patients first, by arrival; then expected ones by appointment time; then everything finished or missed. */
    private static final Comparator<Appointment> DESK_ORDER = Comparator
            .comparing((Appointment a) -> DESK_GROUP.get(a.getStatus()))
            .thenComparing(a -> a.getStatus() == AppointmentStatus.CHECKED_IN ? a.getCheckedInAt() : a.getStartsAt());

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

    /** The doctor finished the consultation. Used by the clinical module; an appointment not checked in is left alone. */
    @Transactional
    public void markCompleted(UUID actorId, UUID appointmentId) {
        appointments.findById(appointmentId).filter(a -> a.getStatus() == AppointmentStatus.CHECKED_IN).ifPresent(a -> {
            a.complete(actorId);
            appointments.saveAndFlush(a);
        });
    }

    /** The patient has arrived for today's appointment. Early or late arrivals on the same day are fine. */
    @Transactional
    public AppointmentView checkIn(UUID actorId, UUID id, long expectedVersion) {
        Appointment a = loadScheduled(id, expectedVersion);
        LocalDate today = clock.instant().atZone(ClinicTime.ZONE).toLocalDate();
        if (!a.getStartsAt().atZone(ClinicTime.ZONE).toLocalDate().equals(today)) {
            throw new BusinessRuleException("APPOINTMENT_NOT_TODAY", "Only today's appointments can be checked in");
        }
        Instant arrivedAt = clock.instant();
        a.checkIn(actorId, arrivedAt);
        appointments.saveAndFlush(a);
        events.publishEvent(new AppointmentEvent.CheckedIn(actorId, id));
        events.publishEvent(new PatientArrived(actorId, id, a.getPatientId(), a.getProviderId(), a.getReason(), arrivedAt));
        return viewOf(a);
    }

    /**
     * A patient who arrives without a booking. They are seen in the provider's first open slot that has not finished
     * (one in progress counts) and are checked in at once. When the provider has nothing left today, staff are told so
     * and can choose another provider.
     */
    @Transactional
    public AppointmentView addWalkIn(UUID actorId, UUID patientId, UUID providerId, String reason) {
        PatientBrief patient = patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        if (patient.archived()) {
            throw new BusinessRuleException("PATIENT_ARCHIVED", "Archived patients cannot be added. Restore first");
        }
        StaffMember provider = activeProvider(providerId);
        Instant now = clock.instant();
        LocalDate today = now.atZone(ClinicTime.ZONE).toLocalDate();
        if (appointments.existsByPatientIdAndStatusInAndStartsAtGreaterThanEqualAndStartsAtLessThan(patientId,
                Set.of(AppointmentStatus.SCHEDULED, AppointmentStatus.CHECKED_IN),
                today.atStartOfDay(ClinicTime.ZONE).toInstant(), today.plusDays(1).atStartOfDay(ClinicTime.ZONE).toInstant())) {
            throw new BusinessRuleException("PATIENT_HAS_APPOINTMENT_TODAY",
                    "This patient already has an appointment today. Check that one in instead");
        }
        Slot slot = availability.findWalkInSlot(providerId, now).orElseThrow(() -> new BusinessRuleException(
                "NO_SLOT_TODAY", "This provider has no open slot left today. Choose another provider"));
        if (appointments.existsByPatientIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
                patientId, OCCUPYING, slot.end(), slot.start())) {
            throw patientBusy();
        }
        Appointment saved;
        try {
            saved = appointments.saveAndFlush(Appointment.walkIn(patientId, providerId, slot.start(), slot.end(),
                    reason, actorId, now));
        } catch (DataIntegrityViolationException e) {
            throw raced(e);
        }
        events.publishEvent(new AppointmentEvent.WalkInAdded(actorId, saved.getId(), patientId, providerId));
        events.publishEvent(new PatientArrived(actorId, saved.getId(), patientId, providerId, reason, now));
        return view(saved, patient, provider);
    }

    /**
     * One clinic day's appointments for the desk, optionally for one provider or one status. Listing shows who is at
     * the clinic, so it is audited like a patient search: the filters used and the row count, never the names.
     */
    @Transactional
    public QueueView queue(UUID actorId, LocalDate date, UUID providerId, AppointmentStatus status) {
        LocalDate day = date != null ? date : clock.instant().atZone(ClinicTime.ZONE).toLocalDate();
        Instant from = day.atStartOfDay(ClinicTime.ZONE).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(ClinicTime.ZONE).toInstant();

        Specification<Appointment> spec = (root, q, cb) -> cb.and(
                cb.greaterThanOrEqualTo(root.get("startsAt"), from), cb.lessThan(root.get("startsAt"), to));
        if (providerId != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("providerId"), providerId));
        }
        if (status != null) {
            spec = spec.and((root, q, cb) -> cb.equal(root.get("status"), status));
        }
        var page = appointments.findAll(spec, PageRequest.of(0, MAX_QUEUE, Sort.by("startsAt")));
        List<Appointment> rows = new ArrayList<>(page.getContent());
        rows.sort(DESK_ORDER);

        Map<UUID, PatientBrief> people = patients.findAll(
                rows.stream().map(Appointment::getPatientId).collect(Collectors.toSet()));
        Map<UUID, StaffMember> providers = new HashMap<>();
        rows.stream().map(Appointment::getProviderId).distinct()
                .forEach(p -> staff.find(p).ifPresent(m -> providers.put(p, m)));
        List<AppointmentView> entries = rows.stream()
                .filter(a -> people.containsKey(a.getPatientId()) && providers.containsKey(a.getProviderId()))
                .map(a -> view(a, people.get(a.getPatientId()), providers.get(a.getProviderId())))
                .toList();

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (AppointmentStatus st : AppointmentStatus.values()) {
            counts.put(st.name(), 0);
        }
        rows.forEach(a -> counts.merge(a.getStatus().name(), 1, Integer::sum));

        List<String> filters = new ArrayList<>();
        filters.add("date");
        if (providerId != null) {
            filters.add("provider");
        }
        if (status != null) {
            filters.add("status");
        }
        events.publishEvent(new AppointmentEvent.Listed(actorId, filters, entries.size()));
        return new QueueView(day, counts, entries, page.getTotalElements() > MAX_QUEUE);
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
                a.getStatus().name(), a.getSource().name(), a.getReason(), a.getCheckedInAt(), a.getVersion());
    }
}
