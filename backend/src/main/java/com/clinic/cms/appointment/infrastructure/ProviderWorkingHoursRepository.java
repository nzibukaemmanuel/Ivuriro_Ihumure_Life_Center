package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderWorkingHoursRepository extends JpaRepository<ProviderWorkingHours, UUID> {
}
