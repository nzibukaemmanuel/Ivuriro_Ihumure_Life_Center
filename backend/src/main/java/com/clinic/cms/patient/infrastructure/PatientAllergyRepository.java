package com.clinic.cms.patient.infrastructure;

import com.clinic.cms.patient.domain.AllergyStatus;
import com.clinic.cms.patient.domain.PatientAllergy;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientAllergyRepository extends JpaRepository<PatientAllergy, UUID> {
    List<PatientAllergy> findByPatientIdOrderByCreatedAtDesc(UUID patientId);

    boolean existsByPatientIdAndStatusAndSubstanceIgnoreCase(UUID patientId, AllergyStatus status, String substance);
}
