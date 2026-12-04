package com.clinic.cms.clinical.application;

import com.clinic.cms.clinical.application.ConsultationView.DiagnosisView;
import com.clinic.cms.clinical.application.TimelineView.Entry;
import com.clinic.cms.clinical.application.TimelineView.Vitals;
import com.clinic.cms.clinical.application.VisitView.PersonRef;
import com.clinic.cms.clinical.application.VisitView.StaffRef;
import com.clinic.cms.clinical.domain.Consultation;
import com.clinic.cms.clinical.domain.ConsultationAddendum;
import com.clinic.cms.clinical.domain.NursingAssessment;
import com.clinic.cms.clinical.domain.Visit;
import com.clinic.cms.clinical.infrastructure.ConsultationAddendumRepository;
import com.clinic.cms.clinical.infrastructure.ConsultationRepository;
import com.clinic.cms.clinical.infrastructure.NursingAssessmentRepository;
import com.clinic.cms.clinical.infrastructure.VisitRepository;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.patient.application.PatientLookup;
import com.clinic.cms.patient.application.PatientLookup.PatientBrief;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The patient's medical history across visits. Anyone who may read clinical records sees every doctor's completed
 * notes (continuity of care), and each look is audited. Drafts stay private to the doctor writing them.
 */
@Service
@RequiredArgsConstructor
public class TimelineService {

    private static final int LIMIT = 200;

    private final VisitRepository visits;
    private final NursingAssessmentRepository assessments;
    private final ConsultationRepository consultations;
    private final ConsultationAddendumRepository addenda;
    private final PatientLookup patients;
    private final StaffDirectory staff;
    private final ApplicationEventPublisher events;

    @Transactional
    public TimelineView forPatient(UUID actorId, UUID patientId) {
        PatientBrief patient = patients.find(patientId).orElseThrow(() -> new NotFoundException("Patient not found"));
        List<Visit> found = visits.findTop200ByPatientIdOrderByArrivedAtDescIdDesc(patientId);
        List<UUID> visitIds = found.stream().map(Visit::getId).toList();

        Map<UUID, NursingAssessment> latest = new HashMap<>();
        if (!visitIds.isEmpty()) {
            for (NursingAssessment a : assessments.findByVisitIdInOrderByRecordedAtDescIdDesc(visitIds)) {
                latest.putIfAbsent(a.getVisitId(), a);
            }
        }
        Map<UUID, Consultation> notes = visitIds.isEmpty() ? Map.of()
                : consultations.findByVisitIdIn(visitIds).stream().collect(Collectors.toMap(Consultation::getVisitId, c -> c));
        Map<UUID, Long> addendaCounts = notes.isEmpty() ? Map.of()
                : addenda.findByConsultationIdIn(notes.values().stream().map(Consultation::getId).toList()).stream()
                        .collect(Collectors.groupingBy(ConsultationAddendum::getConsultationId, Collectors.counting()));
        Map<UUID, String> doctors = new HashMap<>();

        List<Entry> entries = found.stream().map(v -> {
            String doctor = doctors.computeIfAbsent(v.getProviderId(),
                    id -> staff.find(id).map(StaffMember::fullName).orElse("Unknown"));
            Consultation c = notes.get(v.getId());
            boolean done = c != null && !c.isDraft();
            NursingAssessment a = latest.get(v.getId());
            return new Entry(v.getId(), v.getArrivedAt(), new StaffRef(v.getProviderId(), doctor), v.getStatus().name(),
                    v.getPriority().name(), v.getChiefComplaint(),
                    a == null ? null : new Vitals(a.getTemperatureC(), a.getPulseBpm(), a.getSystolicMmhg(), a.getDiastolicMmhg(),
                            a.getOxygenPercent(), a.getWeightKg()),
                    c == null ? "NONE" : done ? "COMPLETED" : "DRAFT",
                    done ? c.getDiagnoses().stream().map(d -> new DiagnosisView(d.icd10Code(), d.description(), d.primary())).toList()
                            : List.of(),
                    done ? addendaCounts.getOrDefault(c.getId(), 0L).intValue() : 0);
        }).toList();

        events.publishEvent(new ClinicalEvent.TimelineViewed(actorId, patientId, entries.size()));
        return new TimelineView(new PersonRef(patient.id(), patient.patientNumber(), patient.fullName()), entries.size(),
                found.isEmpty() ? null : found.get(0).getArrivedAt(), entries, found.size() >= LIMIT);
    }
}
