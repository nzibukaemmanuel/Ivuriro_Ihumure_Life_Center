package com.clinic.cms.appointment.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * One clinic day. Entries are ordered for the desk: patients waiting first (earliest arrival first), then those still
 * expected (by appointment time), then finished, missed and cancelled ones.
 *
 * @param counts    how many appointments are in each status (every status is present, zero or more)
 * @param truncated true when the day had more appointments than one response carries
 */
public record QueueView(LocalDate date, Map<String, Integer> counts, List<AppointmentView> entries, boolean truncated) {
}
