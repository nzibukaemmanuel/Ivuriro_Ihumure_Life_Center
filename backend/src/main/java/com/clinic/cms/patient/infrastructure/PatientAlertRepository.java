package com.clinic.cms.patient.infrastructure;

import com.clinic.cms.patient.domain.PatientAlert;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientAlertRepository extends JpaRepository<PatientAlert, UUID> {
    List<PatientAlert> findByPatientIdOrderByCreatedAtDesc(UUID patientId);
}
