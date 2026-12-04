package com.clinic.cms.appointment.infrastructure;

import com.clinic.cms.appointment.domain.Appointment;
import com.clinic.cms.appointment.domain.AppointmentStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<Appointment> {

    /** Appointments of a provider in the given statuses that overlap [from, to). */
    long countByProviderIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
            UUID providerId, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    /** The appointments of a provider in the given statuses that overlap [from, to). */
    java.util.List<Appointment> findByProviderIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
            UUID providerId, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    boolean existsByPatientIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
            UUID patientId, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    /** Like the patient overlap check, but ignoring one appointment (the one being moved). */
    boolean existsByPatientIdAndIdNotAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
            UUID patientId, UUID excludedId, Collection<AppointmentStatus> statuses, Instant to, Instant from);

    /** Whether the patient has an appointment starting in [from, to) in any of the given statuses. */
    boolean existsByPatientIdAndStatusInAndStartsAtGreaterThanEqualAndStartsAtLessThan(
            UUID patientId, Collection<AppointmentStatus> statuses, Instant from, Instant to);
}
