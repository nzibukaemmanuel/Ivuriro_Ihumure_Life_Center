package com.clinic.cms.clinical.domain;

public enum VisitStatus {
    /** Arrived; no nursing assessment yet. */
    WAITING,
    /** Vitals and triage recorded; the doctor can see the patient. */
    READY_FOR_DOCTOR,
    IN_CONSULTATION,
    COMPLETED;

    public boolean isActive() {
        return this != COMPLETED;
    }
}
