package com.clinic.cms.appointment.application;

import java.time.Instant;
import java.util.UUID;

/**
 * Published inside the check-in transaction (booked or walk-in) so the clinical module can open a visit without the
 * appointment module knowing about it. It carries the visit reason, which is clinical free text: it is deliberately
 * not part of {@link AppointmentEvent}, whose records the audit log reads.
 */
public record PatientArrived(UUID actorId, UUID appointmentId, UUID patientId, UUID providerId, String reason,
                             Instant arrivedAt) {
}
