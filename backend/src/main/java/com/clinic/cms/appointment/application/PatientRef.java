package com.clinic.cms.appointment.application;

import java.util.UUID;

/** Who the appointment is for: just enough to recognise the person at the desk. */
public record PatientRef(UUID id, String patientNumber, String fullName) {
}
