package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderWorkingHoursRepository extends JpaRepository<ProviderWorkingHours, UUID> {

    List<ProviderWorkingHours> findByProviderIdOrderByWeekdayAscStartMinuteAsc(UUID providerId);

    void deleteByProviderId(UUID providerId);
}
