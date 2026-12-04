package com.clinic.cms.appointment.application;

import java.time.Instant;
import java.util.UUID;

public record AppointmentView(UUID id, PatientRef patient, ProviderView provider, Instant startsAt, Instant endsAt,
                              String status, String source, String reason, Instant checkedInAt,
                              long version) {
}
