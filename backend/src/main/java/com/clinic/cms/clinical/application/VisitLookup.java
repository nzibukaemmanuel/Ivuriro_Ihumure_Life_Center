package com.clinic.cms.clinical.application;

import com.clinic.cms.clinical.domain.VisitStatus;
import com.clinic.cms.clinical.infrastructure.VisitRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The few facts other modules (such as the laboratory or billing) may ask about a visit, without reading clinical tables. */
@Service
@RequiredArgsConstructor
public class VisitLookup {

    private final VisitRepository visits;

    /** {@code completed} is true once the doctor has finished the consultation. */
    public record VisitBrief(UUID id, UUID patientId, UUID providerId, boolean completed) { }

    /** A visit as a list entry: when the patient arrived and whether it is finished. */
    public record VisitSummary(UUID id, Instant arrivedAt, boolean completed) { }

    @Transactional(readOnly = true)
    public Optional<VisitBrief> find(UUID visitId) {
        return visits.findById(visitId)
                .map(v -> new VisitBrief(v.getId(), v.getPatientId(), v.getProviderId(), v.getStatus() == VisitStatus.COMPLETED));
    }

    /** A patient's visits, newest first (at most the latest 200). */
    @Transactional(readOnly = true)
    public List<VisitSummary> forPatient(UUID patientId) {
        return visits.findTop200ByPatientIdOrderByArrivedAtDescIdDesc(patientId).stream()
                .map(v -> new VisitSummary(v.getId(), v.getArrivedAt(), v.getStatus() == VisitStatus.COMPLETED))
                .toList();
    }
}
