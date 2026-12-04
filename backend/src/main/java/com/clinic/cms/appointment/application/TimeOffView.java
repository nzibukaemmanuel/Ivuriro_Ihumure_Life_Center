package com.clinic.cms.appointment.application;

import java.time.Instant;
import java.util.UUID;

/** @param affectedAppointments appointments already booked inside this period (only filled when it was just added) */
public record TimeOffView(UUID id, Instant startsAt, Instant endsAt, String reason, Integer affectedAppointments) {
}
