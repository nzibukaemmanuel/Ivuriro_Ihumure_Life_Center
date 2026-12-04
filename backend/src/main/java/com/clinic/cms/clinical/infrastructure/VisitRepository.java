package com.clinic.cms.clinical.infrastructure;

import com.clinic.cms.clinical.domain.Visit;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VisitRepository extends JpaRepository<Visit, UUID> {

    /** A patient's visits, newest first, capped so one very long history cannot load without limit. */
    List<Visit> findTop200ByPatientIdOrderByArrivedAtDescIdDesc(UUID patientId);

    boolean existsByAppointmentId(UUID appointmentId);

    List<Visit> findByArrivedAtGreaterThanEqualAndArrivedAtLessThan(Instant from, Instant to);
}
