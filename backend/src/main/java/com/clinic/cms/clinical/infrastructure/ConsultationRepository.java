package com.clinic.cms.clinical.infrastructure;

import com.clinic.cms.clinical.domain.Consultation;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsultationRepository extends JpaRepository<Consultation, UUID> {

    Optional<Consultation> findByVisitId(UUID visitId);

    java.util.List<Consultation> findByVisitIdIn(java.util.Collection<UUID> visitIds);
}
