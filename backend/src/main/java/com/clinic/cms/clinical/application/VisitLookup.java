package com.clinic.cms.clinical.application;

import com.clinic.cms.clinical.domain.VisitStatus;
import com.clinic.cms.clinical.infrastructure.VisitRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The few facts other modules (such as the laboratory) may ask about a visit, without reading clinical tables. */
@Service
@RequiredArgsConstructor
public class VisitLookup {

    private final VisitRepository visits;

    /** {@code completed} is true once the doctor has finished the consultation. */
    public record VisitBrief(UUID id, UUID patientId, UUID providerId, boolean completed) { }

    @Transactional(readOnly = true)
    public Optional<VisitBrief> find(UUID visitId) {
        return visits.findById(visitId)
                .map(v -> new VisitBrief(v.getId(), v.getPatientId(), v.getProviderId(), v.getStatus() == VisitStatus.COMPLETED));
    }
}
