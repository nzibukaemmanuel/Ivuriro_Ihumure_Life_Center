package com.clinic.cms.appointment.domain;

import java.time.Instant;

/** One bookable period. */
public record Slot(Instant start, Instant end) {

    public boolean overlaps(Instant otherStart, Instant otherEnd) {
        return start.isBefore(otherEnd) && end.isAfter(otherStart);
    }
}
