package com.clinic.cms.clinical.application;

import com.clinic.cms.appointment.application.PatientArrived;
import com.clinic.cms.clinical.application.VisitView.AssessmentView;
import com.clinic.cms.clinical.application.VisitView.PersonRef;
import com.clinic.cms.clinical.application.VisitView.StaffRef;
import com.clinic.cms.clinical.domain.NursingAssessment;
import com.clinic.cms.clinical.domain.NursingAssessment.Readings;
import com.clinic.cms.clinical.domain.TriagePriority;
import com.clinic.cms.clinical.domain.Visit;
import com.clinic.cms.clinical.domain.VisitStatus;
import com.clinic.cms.clinical.infrastructure.NursingAssessmentRepository;
import com.clinic.cms.clinical.infrastructure.VisitRepository;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Visits and nursing assessments. A visit opens by itself when a patient is checked in. */
@Service
@RequiredArgsConstructor
public class VisitService {

    private static final ZoneId CLINIC_ZONE = ZoneId.of("Africa/Kampala");
    private static final int MAX_ROWS = 500;

    private final VisitRepository visits;
    private final NursingAssessmentRepository assessments;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** Runs in the check-in transaction: if the visit cannot be opened, the check-in is rolled back too. */
    @EventListener
    @Transactional
    void on(PatientArrived arrival) {
        if (visits.existsByAppointmentId(arrival.appointmentId())) {
            return;
        }
        Visit saved = visits.saveAndFlush(new Visit(arrival.patientId(), arrival.providerId(), arrival.appointmentId(),
                arrival.reason(), arrival.arrivedAt()));
        events.publishEvent(new ClinicalEvent.VisitOpened(arrival.actorId(), saved.getId(), arrival.patientId(),
                arrival.providerId()));
    }

    /** One clinic day's visits (default today): patients still to be seen first, most urgent first, then those finished. */
    @Transactional
    public List<VisitView> day(UUID actorId, LocalDate date) {
        LocalDate day = date != null ? date : LocalDate.now(clock.withZone(CLINIC_ZONE));
        List<Visit> found = visits.findByArrivedAtGreaterThanEqualAndArrivedAtLessThan(
                day.atStartOfDay(CLINIC_ZONE).toInstant(), day.plusDays(1).atStartOfDay(CLINIC_ZONE).toInstant());
        List<Visit> ordered = found.stream()
                .sorted(Comparator.comparing((Visit v) -> !v.getStatus().isActive())
                        .thenComparing(v -> v.getStatus().isActive() ? v.getPriority() : TriagePriority.ROUTINE)
                        .thenComparing(Visit::getArrivedAt))
                .limit(MAX_ROWS).toList();

        Map<UUID, NursingAssessment> latest = latestFor(ordered.stream().map(Visit::getId).toList());
        Names names = names(ordered, latest.values());
        events.publishEvent(new ClinicalEvent.VisitsListed(actorId, ordered.size()));
        return ordered.stream().map(v -> view(v, latest.get(v.getId()), List.of(), names)).toList();
    }

    @Transactional
    public VisitView get(UUID actorId, UUID visitId) {
        Visit visit = visits.findById(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        List<NursingAssessment> history = assessments.findByVisitIdOrderByRecordedAtDescIdDesc(visitId);
        Names names = names(List.of(visit), history);
        events.publishEvent(new ClinicalEvent.VisitViewed(actorId, visitId));
        return view(visit, history.isEmpty() ? null : history.get(0), history, names);
    }

    @Transactional
    public VisitView recordAssessment(UUID actorId, UUID visitId, Readings readings, String chiefComplaint,
                                      TriagePriority priority, String note) {
        requireValid(readings, chiefComplaint);
        Visit visit = visits.findById(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        visit.assessed(priority, chiefComplaint.trim());
        visits.saveAndFlush(visit);
        NursingAssessment saved = assessments.saveAndFlush(new NursingAssessment(visitId, readings, chiefComplaint.trim(),
                priority, note == null || note.isBlank() ? null : note.trim(), actorId));
        events.publishEvent(new ClinicalEvent.AssessmentRecorded(actorId, saved.getId(), visitId, priority.name()));

        List<NursingAssessment> history = assessments.findByVisitIdOrderByRecordedAtDescIdDesc(visitId);
        return view(visit, history.get(0), history, names(List.of(visit), history));
    }

    /** Whether the visit exists and has not been completed: lets other modules ask without reading clinical tables. */
    @Transactional(readOnly = true)
    public boolean isOpen(UUID visitId) {
        return visits.findById(visitId).map(v -> v.getStatus() != VisitStatus.COMPLETED).orElse(false);
    }

    // ---- helpers ----

    private static void requireValid(Readings r, String complaint) {
        List<FieldViolation> problems = new java.util.ArrayList<>();
        if (complaint == null || complaint.isBlank()) {
            problems.add(new FieldViolation("chiefComplaint", "Say why the patient has come"));
        }
        if (!r.any()) {
            problems.add(new FieldViolation("temperatureC", "Record at least one measurement"));
        }
        if ((r.systolicMmhg() == null) != (r.diastolicMmhg() == null)) {
            problems.add(new FieldViolation("diastolicMmhg", "Blood pressure needs both numbers"));
        } else if (r.systolicMmhg() != null && r.systolicMmhg() <= r.diastolicMmhg()) {
            problems.add(new FieldViolation("systolicMmhg", "The top number must be higher than the bottom number"));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
    }

    private Map<UUID, NursingAssessment> latestFor(Collection<UUID> visitIds) {
        Map<UUID, NursingAssessment> latest = new HashMap<>();
        if (visitIds.isEmpty()) {
            return latest;
        }
        // newest first, so the first one seen for each visit is its current assessment
        for (NursingAssessment a : assessments.findByVisitIdInOrderByRecordedAtDescIdDesc(visitIds)) {
            latest.putIfAbsent(a.getVisitId(), a);
        }
        return latest;
    }

    private record Names(Map<UUID, PatientBrief> patients, Map<UUID, String> staff) { }

    private Names names(Collection<Visit> forVisits, Collection<NursingAssessment> forAssessments) {
        Map<UUID, PatientBrief> people = patients.findAll(forVisits.stream().map(Visit::getPatientId).distinct().toList());
        Set<UUID> staffIds = new HashSet<>();
        forVisits.forEach(v -> staffIds.add(v.getProviderId()));
        forAssessments.forEach(a -> staffIds.add(a.getRecordedBy()));
        Map<UUID, String> staffNames = new LinkedHashMap<>();
        staffIds.forEach(id -> staff.find(id).map(StaffMember::fullName).ifPresent(n -> staffNames.put(id, n)));
        return new Names(people, staffNames);
    }

    private VisitView view(Visit v, NursingAssessment latest, List<NursingAssessment> history, Names names) {
        PatientBrief p = names.patients().get(v.getPatientId());
        return new VisitView(v.getId(),
                new PersonRef(v.getPatientId(), p == null ? "" : p.patientNumber(), p == null ? "Unknown patient" : p.fullName()),
                new StaffRef(v.getProviderId(), names.staff().getOrDefault(v.getProviderId(), "Unknown")),
                v.getAppointmentId(), v.getStatus().name(), v.getPriority().name(), v.getChiefComplaint(), v.getArrivedAt(),
                latest == null ? null : assessmentView(latest, names),
                history.stream().map(a -> assessmentView(a, names)).toList(), v.getVersion());
    }

    private static AssessmentView assessmentView(NursingAssessment a, Names names) {
        return new AssessmentView(a.getId(), a.getTemperatureC(), a.getPulseBpm(), a.getSystolicMmhg(), a.getDiastolicMmhg(),
                a.getRespiratoryRate(), a.getOxygenPercent(), a.getWeightKg(), a.getHeightCm(), a.bmi(), a.getPainScore(),
                a.getChiefComplaint(), a.getPriority().name(), a.getNote(), a.getRecordedAt(),
                names.staff().get(a.getRecordedBy()));
    }
}
