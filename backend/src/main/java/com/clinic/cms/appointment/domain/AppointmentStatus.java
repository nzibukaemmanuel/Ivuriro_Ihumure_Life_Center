package com.clinic.cms.appointment.domain;

public enum AppointmentStatus {
    SCHEDULED, CHECKED_IN, COMPLETED, CANCELLED, NO_SHOW;

    /** Whether an appointment in this status still occupies the provider's and the patient's time. */
    public boolean occupiesTime() {
        return this == SCHEDULED || this == CHECKED_IN || this == COMPLETED;
    }
}
