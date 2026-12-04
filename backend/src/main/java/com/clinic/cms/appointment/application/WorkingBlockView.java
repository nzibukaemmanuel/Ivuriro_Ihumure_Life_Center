package com.clinic.cms.appointment.application;

/** One block of weekly hours. Times are clinic-local "HH:mm". */
public record WorkingBlockView(String day, String start, String end, int slotMinutes) {
}
