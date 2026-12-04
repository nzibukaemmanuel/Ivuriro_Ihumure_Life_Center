package com.clinic.cms.appointment.application;

import java.time.LocalDate;
import java.util.List;

/** Free slots on one clinic-local date; empty when the provider is off, fully booked or not working. */
public record DayAvailability(LocalDate date, List<SlotView> slots) {
}
