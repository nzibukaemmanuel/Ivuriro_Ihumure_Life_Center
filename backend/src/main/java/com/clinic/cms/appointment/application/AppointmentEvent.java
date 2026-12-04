package com.clinic.cms.appointment.application;

import java.time.Instant;
import java.util.UUID;

/** Changes to appointments, published for the audit module. Ids and times only, never the visit reason. */
public sealed interface AppointmentEvent {

    record Booked(UUID actorId, UUID appointmentId, UUID patientId, UUID providerId, Instant startsAt)
            implements AppointmentEvent { }

    /** Someone opened one appointment (it shows a patient name, so the read is recorded). */
    record Viewed(UUID actorId, UUID appointmentId) implements AppointmentEvent { }

    record Rescheduled(UUID actorId, UUID appointmentId, UUID providerId, Instant from, Instant to)
            implements AppointmentEvent { }

    record Cancelled(UUID actorId, UUID appointmentId) implements AppointmentEvent { }

    record NoShow(UUID actorId, UUID appointmentId) implements AppointmentEvent { }

    record CheckedIn(UUID actorId, UUID appointmentId) implements AppointmentEvent { }

    record WalkInAdded(UUID actorId, UUID appointmentId, UUID patientId, UUID providerId) implements AppointmentEvent { }

    /** A staff member listed a day's appointments. Which filters were used and how many rows, never who was on the list. */
    record Listed(UUID actorId, java.util.List<String> filters, int resultCount) implements AppointmentEvent { }
}
