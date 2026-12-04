package com.clinic.cms.appointment.application;

import java.time.Instant;

public record SlotView(Instant start, Instant end) {
}
