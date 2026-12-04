package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.ProviderTimeOff;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderTimeOffRepository extends JpaRepository<ProviderTimeOff, UUID> {
}
