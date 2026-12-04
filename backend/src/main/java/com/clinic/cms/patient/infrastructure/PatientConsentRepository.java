package com.clinic.cms.patient.infrastructure;

import com.clinic.cms.patient.domain.PatientConsent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientConsentRepository extends JpaRepository<PatientConsent, UUID> {
    /** Newest first, so the first row of each type is the current decision. */
    List<PatientConsent> findByPatientIdOrderByRecordedAtDesc(UUID patientId);
}
