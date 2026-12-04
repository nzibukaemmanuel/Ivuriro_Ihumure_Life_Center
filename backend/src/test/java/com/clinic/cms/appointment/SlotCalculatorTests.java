package com.clinic.cms.appointment;

import static org.assertj.core.api.Assertions.assertThat;

import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.domain.Slot;
import com.clinic.cms.appointment.domain.SlotCalculator;
import com.clinic.cms.appointment.domain.SlotCalculator.Busy;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SlotCalculatorTests {

    private static final UUID DOCTOR = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final Instant LONG_AGO = Instant.parse("2026-01-01T00:00:00Z");

    private static ProviderWorkingHours block(DayOfWeek day, String start, String end, int slot) {
        return new ProviderWorkingHours(DOCTOR, day, LocalTime.parse(start), LocalTime.parse(end), slot, null);
    }

    /** Kampala is UTC+3, so 08:00 local is 05:00Z. */
    private static Instant local(String date, String time) {
        return Instant.parse(date + "T" + time + ":00Z").minusSeconds(3 * 3600);
    }

    private static List<String> starts(List<Slot> slots) {
        return slots.stream().map(s -> s.start().toString()).toList();
    }

    @Test
    void cutsAWorkingBlockIntoSlotsInClinicLocalTime() {
        var hours = List.of(block(DayOfWeek.MONDAY, "08:00", "10:00", 30));
        List<Slot> slots = SlotCalculator.slotsOn(MONDAY, hours, List.of(), LONG_AGO);

        assertThat(starts(slots)).containsExactly(
                "2026-12-07T05:00:00Z", "2026-12-07T05:30:00Z", "2026-12-07T06:00:00Z", "2026-12-07T06:30:00Z");
        assertThat(slots.get(3).end()).isEqualTo(Instant.parse("2026-12-07T07:00:00Z")); // 10:00 local, never later
    }

    @Test
    void aBreakBetweenTwoBlocksOffersNothingInTheGap() {
        var hours = List.of(block(DayOfWeek.MONDAY, "14:00", "15:00", 30), block(DayOfWeek.MONDAY, "08:00", "09:00", 30));
        assertThat(starts(SlotCalculator.slotsOn(MONDAY, hours, List.of(), LONG_AGO)))
                .containsExactly("2026-12-07T05:00:00Z", "2026-12-07T05:30:00Z", "2026-12-07T11:00:00Z", "2026-12-07T11:30:00Z");
    }

    @Test
    void aBookedAppointmentRemovesOnlyItsOwnSlotAndLeavesBackToBackNeighbours() {
        var hours = List.of(block(DayOfWeek.MONDAY, "08:00", "10:00", 30));
        var busy = List.of(new Busy(local("2026-12-07", "08:30"), local("2026-12-07", "09:00")));
        assertThat(starts(SlotCalculator.slotsOn(MONDAY, hours, busy, LONG_AGO)))
                .containsExactly("2026-12-07T05:00:00Z", "2026-12-07T06:00:00Z", "2026-12-07T06:30:00Z");
    }

    @Test
    void anythingOverlappingEvenPartlyRemovesTheSlot() {
        var hours = List.of(block(DayOfWeek.MONDAY, "08:00", "10:00", 30));
        // time off 08:45-09:15 touches the 08:30 and 09:00 slots
        var busy = List.of(new Busy(local("2026-12-07", "08:45"), local("2026-12-07", "09:15")));
        assertThat(starts(SlotCalculator.slotsOn(MONDAY, hours, busy, LONG_AGO)))
                .containsExactly("2026-12-07T05:00:00Z", "2026-12-07T06:30:00Z");
    }

    @Test
    void slotsThatAlreadyStartedOrStartRightNowAreNotOffered() {
        var hours = List.of(block(DayOfWeek.MONDAY, "08:00", "10:00", 30));
        Instant now = local("2026-12-07", "08:30");
        assertThat(starts(SlotCalculator.slotsOn(MONDAY, hours, List.of(), now)))
                .containsExactly("2026-12-07T06:00:00Z", "2026-12-07T06:30:00Z");
    }

    @Test
    void everyDayInTheRangeIsListedAndDaysOffAreEmpty() {
        var hours = List.of(block(DayOfWeek.MONDAY, "08:00", "09:00", 30), block(DayOfWeek.WEDNESDAY, "08:00", "09:00", 60));
        var days = SlotCalculator.freeSlots(hours, List.of(), MONDAY, MONDAY.plusDays(6), LONG_AGO);

        assertThat(days).hasSize(7);
        assertThat(days.get(MONDAY)).hasSize(2);
        assertThat(days.get(MONDAY.plusDays(1))).isEmpty();
        assertThat(days.get(MONDAY.plusDays(2))).hasSize(1);
        assertThat(days.get(MONDAY.plusDays(6))).isEmpty();
    }

    @Test
    void anEarlyMorningSlotBelongsToTheClinicDayNotTheUtcDay() {
        var hours = List.of(block(DayOfWeek.MONDAY, "00:00", "01:00", 30));
        // 00:00 Monday in Kampala is still Sunday in UTC
        assertThat(starts(SlotCalculator.slotsOn(MONDAY, hours, List.of(), LONG_AGO)))
                .containsExactly("2026-12-06T21:00:00Z", "2026-12-06T21:30:00Z");
        assertThat(SlotCalculator.slotsOn(MONDAY.minusDays(1), hours, List.of(), LONG_AGO)).isEmpty();
    }

    @Test
    void noHoursMeansNoSlots() {
        assertThat(SlotCalculator.freeSlots(List.of(), List.of(), MONDAY, MONDAY.plusDays(2), LONG_AGO).values())
                .allSatisfy(day -> assertThat(day).isEmpty());
    }
}
