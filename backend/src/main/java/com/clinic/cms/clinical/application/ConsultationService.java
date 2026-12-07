package com.clinic.cms.clinical.application;

import com.clinic.cms.appointment.application.AppointmentService;
import com.clinic.cms.clinical.application.ConsultationView.AddendumView;
import com.clinic.cms.clinical.application.ConsultationView.DiagnosisView;
import com.clinic.cms.clinical.application.VisitView.PersonRef;
import com.clinic.cms.clinical.application.VisitView.StaffRef;
import com.clinic.cms.clinical.domain.Consultation;
import com.clinic.cms.clinical.domain.ConsultationAddendum;
import com.clinic.cms.clinical.domain.Diagnosis;
import com.clinic.cms.clinical.domain.Visit;
import com.clinic.cms.clinical.infrastructure.ConsultationAddendumRepository;
import com.clinic.cms.clinical.infrastructure.ConsultationRepository;
import com.clinic.cms.clinical.infrastructure.VisitRepository;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The doctor's consultation. Only the doctor the visit belongs to writes the note. It is a draft that can be saved
 * as often as needed; completing it freezes it and finishes the visit, and later changes are dated addenda.
 */
@Service
@RequiredArgsConstructor
public class ConsultationService {

    private static final Pattern ICD10 = Pattern.compile("^[A-Z][0-9]{2}(\\.[0-9A-Z]{1,4})?$");
    private static final int MAX_DIAGNOSES = 10;

    private final ConsultationRepository consultations;
    private final ConsultationAddendumRepository addenda;
    private final VisitRepository visits;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final AppointmentService appointments;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** What the doctor typed for one diagnosis. */
    public record DiagnosisInput(String icd10Code, String description, boolean primary) { }

    @Transactional
    public ConsultationView start(UUID actorId, UUID visitId) {
        Visit visit = ownVisit(actorId, visitId);
        Consultation existing = consultations.findByVisitId(visitId).orElse(null);
        if (existing != null) {
            return view(existing, visit);
        }
        visit.startConsultation();
        visits.saveAndFlush(visit);
        Consultation saved = consultations.saveAndFlush(new Consultation(visitId, actorId));
        events.publishEvent(new ClinicalEvent.ConsultationStarted(actorId, saved.getId(), visitId));
        return view(saved, visit);
    }

    @Transactional
    public ConsultationView saveDraft(UUID actorId, UUID visitId, long expectedVersion, String history, String examination,
                                      String plan, List<DiagnosisInput> diagnoses) {
        Visit visit = ownVisit(actorId, visitId);
        Consultation c = consultation(visitId);
        requireVersion(c, expectedVersion);
        c.saveDraft(blankToNull(history), blankToNull(examination), blankToNull(plan), checkedDiagnoses(diagnoses));
        Consultation saved = consultations.saveAndFlush(c);
        events.publishEvent(new ClinicalEvent.ConsultationSaved(actorId, saved.getId(), visitId));
        return view(saved, visit);
    }

    @Transactional
    public ConsultationView complete(UUID actorId, UUID visitId, long expectedVersion, Long feeUgx) {
        Visit visit = ownVisit(actorId, visitId);
        Consultation c = consultation(visitId);
        requireVersion(c, expectedVersion);
        List<FieldViolation> missing = new ArrayList<>();
        if (c.getHistory() == null) {
            missing.add(new FieldViolation("history", "Write the history before completing the note"));
        }
        if (c.getPlan() == null) {
            missing.add(new FieldViolation("plan", "Write the plan before completing the note"));
        }
        if (c.getDiagnoses().isEmpty()) {
            missing.add(new FieldViolation("diagnoses", "Add at least one diagnosis before completing the note"));
        }
        if (!missing.isEmpty()) {
            throw new FieldValidationException(missing);
        }
        c.complete(clock.instant());
        Consultation saved = consultations.saveAndFlush(c);
        visit.finish();
        visits.saveAndFlush(visit);
        appointments.markCompleted(actorId, visit.getAppointmentId());
        events.publishEvent(new ClinicalEvent.ConsultationCompleted(actorId, saved.getId(), visitId, c.getDiagnoses().size(), feeUgx));
        return view(saved, visit);
    }

    @Transactional
    public ConsultationView addAddendum(UUID actorId, UUID visitId, String text) {
        Visit visit = ownVisit(actorId, visitId);
        Consultation c = consultation(visitId);
        if (c.isDraft()) {
            throw new com.clinic.cms.common.error.BusinessRuleException("CONSULTATION_NOT_COMPLETE",
                    "The note is still a draft. Edit it directly; addenda are for completed notes");
        }
        if (text == null || text.isBlank()) {
            throw new FieldValidationException(List.of(new FieldViolation("text", "Write the addendum")));
        }
        ConsultationAddendum saved = addenda.saveAndFlush(new ConsultationAddendum(c.getId(), text.trim(), actorId));
        events.publishEvent(new ClinicalEvent.AddendumAdded(actorId, saved.getId(), c.getId(), visitId));
        return view(c, visit);
    }

    @Transactional
    public ConsultationView get(UUID actorId, UUID visitId) {
        Visit visit = visits.findById(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        Consultation c = consultation(visitId);
        events.publishEvent(new ClinicalEvent.ConsultationViewed(actorId, visitId));
        return view(c, visit);
    }

    /** Common diagnoses matching a code or part of a name. Reference data, so not audited. */
    @Transactional(readOnly = true)
    public List<DiagnosisView> searchCodes(String search) {
        String q = search == null ? "" : search.trim();
        if (q.length() < 2) {
            return List.of();
        }
        return jdbc.sql("select code, description from icd10_codes where code ilike :starts or lower(description) like :contains "
                        + "order by code limit 15")
                .param("starts", q.replace("%", "").replace("_", "") + "%")
                .param("contains", "%" + q.toLowerCase().replace("%", "").replace("_", "") + "%")
                .query((rs, n) -> new DiagnosisView(rs.getString("code"), rs.getString("description"), false)).list();
    }

    // ---- helpers ----

    private Visit ownVisit(UUID actorId, UUID visitId) {
        Visit visit = visits.findById(visitId).orElseThrow(() -> new NotFoundException("Visit not found"));
        if (!visit.getProviderId().equals(actorId)) {
            throw new AccessDeniedException("Only the doctor this patient is with can write this note");
        }
        return visit;
    }

    private Consultation consultation(UUID visitId) {
        return consultations.findByVisitId(visitId).orElseThrow(() -> new NotFoundException("No consultation has been started for this visit"));
    }

    private static void requireVersion(Consultation c, long expected) {
        if (c.getVersion() != expected) {
            throw new ObjectOptimisticLockingFailureException(Consultation.class, c.getId());
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static List<Diagnosis> checkedDiagnoses(List<DiagnosisInput> input) {
        List<DiagnosisInput> list = input == null ? List.of() : input;
        List<FieldViolation> problems = new ArrayList<>();
        if (list.size() > MAX_DIAGNOSES) {
            problems.add(new FieldViolation("diagnoses", "At most " + MAX_DIAGNOSES + " diagnoses"));
        }
        long primaries = list.stream().filter(DiagnosisInput::primary).count();
        if (primaries > 1) {
            problems.add(new FieldViolation("diagnoses", "Only one diagnosis can be the main one"));
        }
        List<Diagnosis> result = new ArrayList<>();
        for (DiagnosisInput d : list) {
            String code = d.icd10Code() == null || d.icd10Code().isBlank() ? null : d.icd10Code().trim().toUpperCase();
            if (code != null && !ICD10.matcher(code).matches()) {
                problems.add(new FieldViolation("diagnoses", "'" + code + "' is not an ICD-10 code such as B50.9"));
            }
            if (d.description() == null || d.description().isBlank()) {
                problems.add(new FieldViolation("diagnoses", "Every diagnosis needs a name"));
                continue;
            }
            // with nothing marked, the first one is the main diagnosis
            boolean primary = d.primary() || (primaries == 0 && result.isEmpty());
            result.add(new Diagnosis(code, d.description().trim(), primary));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        return result;
    }

    private ConsultationView view(Consultation c, Visit visit) {
        PatientBrief p = patients.find(visit.getPatientId()).orElse(null);
        List<ConsultationAddendum> notes = addenda.findByConsultationIdOrderByAddedAtAscIdAsc(c.getId());
        Map<UUID, String> names = new HashMap<>();
        List<UUID> ids = new ArrayList<>(notes.stream().map(ConsultationAddendum::getAddedBy).toList());
        ids.add(c.getDoctorId());
        ids.forEach(id -> names.computeIfAbsent(id, k -> staff.find(k).map(StaffMember::fullName).orElse("Unknown")));
        return new ConsultationView(c.getId(), c.getVisitId(), c.getStatus().name(),
                new PersonRef(visit.getPatientId(), p == null ? "" : p.patientNumber(), p == null ? "Unknown patient" : p.fullName()),
                new StaffRef(c.getDoctorId(), names.get(c.getDoctorId())), c.getHistory(), c.getExamination(), c.getPlan(),
                c.getDiagnoses().stream().map(d -> new DiagnosisView(d.icd10Code(), d.description(), d.primary())).toList(),
                notes.stream().map(a -> new AddendumView(a.getId(), a.getBody(), a.getAddedAt(), names.get(a.getAddedBy()))).toList(),
                c.getStartedAt(), c.getCompletedAt(), c.getVersion());
    }
}
