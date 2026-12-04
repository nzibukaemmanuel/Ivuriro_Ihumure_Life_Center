package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.Appointment;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {
}
