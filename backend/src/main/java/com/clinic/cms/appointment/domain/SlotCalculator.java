package com.clinic.cms.appointment.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/**
 * Works out which slots are free: the provider's weekly blocks cut into slots, minus anything in the past,
 * time off and appointments that still occupy time. Pure function of its inputs, so it is easy to test.
 */
public final class SlotCalculator {

    /** A period that is not available (time off or an existing appointment). */
    public record Busy(Instant start, Instant end) { }

    private SlotCalculator() {
    }

    /** Free slots for each date from {@code from} to {@code to} inclusive (days with none map to an empty list). */
    public static TreeMap<LocalDate, List<Slot>> freeSlots(Collection<ProviderWorkingHours> hours, Collection<Busy> busy,
                                                           LocalDate from, LocalDate to, Instant now) {
        TreeMap<LocalDate, List<Slot>> days = new TreeMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            days.put(date, slotsOn(date, hours, busy, now));
        }
        return days;
    }

    /** All slots a provider could offer on a date, ignoring everything but their weekly hours. */
    public static List<Slot> slotsOn(LocalDate date, Collection<ProviderWorkingHours> hours, Collection<Busy> busy,
                                     Instant now) {
        List<Slot> free = new ArrayList<>();
        hours.stream()
                .filter(h -> h.getWeekday() == date.getDayOfWeek().getValue())
                .sorted((a, b) -> Short.compare(a.getStartMinute(), b.getStartMinute()))
                .forEach(h -> {
                    for (int m = h.getStartMinute(); m + h.getSlotMinutes() <= h.getEndMinute(); m += h.getSlotMinutes()) {
                        Instant start = date.atTime(LocalTime.of(m / 60, m % 60)).atZone(ClinicTime.ZONE).toInstant();
                        Slot slot = new Slot(start, start.plusSeconds(h.getSlotMinutes() * 60L));
                        boolean taken = busy.stream().anyMatch(b -> slot.overlaps(b.start(), b.end()));
                        if (!taken && slot.start().isAfter(now)) {
                            free.add(slot);
                        }
                    }
                });
        return free;
    }
}
