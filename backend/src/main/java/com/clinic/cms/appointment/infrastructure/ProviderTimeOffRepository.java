package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.ProviderTimeOff;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderTimeOffRepository extends JpaRepository<ProviderTimeOff, UUID> {

    /** Time off that has not finished yet, soonest first. */
    List<ProviderTimeOff> findByProviderIdAndEndsAtAfterOrderByStartsAt(UUID providerId, Instant after);

    Optional<ProviderTimeOff> findByIdAndProviderId(UUID id, UUID providerId);

    /** Time off that overlaps [from, to). */
    List<ProviderTimeOff> findByProviderIdAndStartsAtLessThanAndEndsAtGreaterThan(UUID providerId, Instant to, Instant from);
}
