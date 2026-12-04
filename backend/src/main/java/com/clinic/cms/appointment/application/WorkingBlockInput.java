package com.clinic.cms.appointment.application;

/** One requested block, as typed by the user: day name, "HH:mm" times and slot length. Validated by the service. */
public record WorkingBlockInput(String day, String start, String end, Integer slotMinutes) {
}
