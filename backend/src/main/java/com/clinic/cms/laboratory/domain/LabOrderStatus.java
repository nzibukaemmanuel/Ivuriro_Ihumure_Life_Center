package com.clinic.cms.laboratory.domain;

public enum LabOrderStatus {
    ORDERED, COLLECTED, RESULTED, VERIFIED, CANCELLED;

    /** Still needs someone's attention: not final and not cancelled. */
    public boolean isOpen() {
        return this == ORDERED || this == COLLECTED || this == RESULTED;
    }
}
