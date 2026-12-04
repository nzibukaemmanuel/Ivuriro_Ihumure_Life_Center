package com.clinic.cms.clinical.infrastructure;

import com.clinic.cms.clinical.domain.ConsultationAddendum;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsultationAddendumRepository extends JpaRepository<ConsultationAddendum, UUID> {

    List<ConsultationAddendum> findByConsultationIdIn(java.util.Collection<UUID> consultationIds);

    List<ConsultationAddendum> findByConsultationIdOrderByAddedAtAscIdAsc(UUID consultationId);
}
