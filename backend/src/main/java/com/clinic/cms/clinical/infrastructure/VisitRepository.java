package com.clinic.cms.clinical.infrastructure;

import com.clinic.cms.clinical.domain.Visit;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitRepository extends JpaRepository<Visit, UUID> {

    boolean existsByAppointmentId(UUID appointmentId);

    List<Visit> findByArrivedAtGreaterThanEqualAndArrivedAtLessThan(Instant from, Instant to);
}
