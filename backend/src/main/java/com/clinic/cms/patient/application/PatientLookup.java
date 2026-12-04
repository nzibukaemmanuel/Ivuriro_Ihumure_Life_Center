package com.clinic.cms.patient.application;

import com.clinic.cms.patient.infrastructure.PatientRepository;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The little other modules need to know about a patient (who they are, whether the record is open), without
 * opening the full record. Looking someone up here is not "viewing the record", so it is not audited as one.
 */
@Service
@RequiredArgsConstructor
public class PatientLookup {

    public record PatientBrief(UUID id, String patientNumber, String fullName, boolean archived) { }

    private final PatientRepository patients;

    @Transactional(readOnly = true)
    public Optional<PatientBrief> find(UUID id) {
        return patients.findById(id).map(p -> new PatientBrief(p.getId(), p.getPatientNumber(),
                p.getFirstName() + " " + p.getLastName(), p.isArchived()));
    }

    /** Several patients at once (for a list), keyed by id. Unknown ids are simply absent. */
    @Transactional(readOnly = true)
    public Map<UUID, PatientBrief> findAll(Collection<UUID> ids) {
        return patients.findAllById(ids).stream()
                .map(p -> new PatientBrief(p.getId(), p.getPatientNumber(), p.getFirstName() + " " + p.getLastName(), p.isArchived()))
                .collect(Collectors.toMap(PatientBrief::id, b -> b));
    }
}
