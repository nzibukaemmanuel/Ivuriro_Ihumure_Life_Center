package com.clinic.cms.appointment.application;

import com.clinic.cms.appointment.domain.AppointmentStatus;
import com.clinic.cms.appointment.domain.ClinicTime;
import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.domain.Slot;
import com.clinic.cms.appointment.domain.SlotCalculator;
import com.clinic.cms.appointment.domain.SlotCalculator.Busy;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Which slots can still be booked with a provider. Read-only: booking itself is a separate step. */
@Service
@RequiredArgsConstructor
public class AvailabilityService {

    /** Longest range one request may ask for, so a query stays small and the answer stays readable. */
    public static final int MAX_DAYS = 31;
    private static final Set<AppointmentStatus> OCCUPYING = Set.of(
            AppointmentStatus.SCHEDULED, AppointmentStatus.CHECKED_IN, AppointmentStatus.COMPLETED);

    private final StaffDirectory staff;
    private final ProviderWorkingHoursRepository hours;
    private final ProviderTimeOffRepository timeOff;
    private final AppointmentRepository appointments;
    private final Clock clock;

    /** Free slots for each clinic-local date from {@code from} to {@code to} inclusive. */
    @Transactional(readOnly = true)
    public AvailabilityView availability(UUID providerId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        StaffMember provider = staff.findWithRole(providerId, ScheduleService.PROVIDER_ROLE)
                .orElseThrow(() -> new NotFoundException("Provider not found"));

        List<LocalDate> dates = from.datesUntil(to.plusDays(1)).toList();
        List<DayAvailability> days = new ArrayList<>();
        var free = provider.active() ? compute(providerId, from, to) : null;
        for (LocalDate d : dates) {
            List<SlotView> slots = free == null ? List.of()
                    : free.get(d).stream().map(s -> new SlotView(s.start(), s.end())).toList();
            days.add(new DayAvailability(d, slots));
        }
        return new AvailabilityView(new ProviderView(provider.id(), provider.fullName()), days);
    }

    /**
     * The free slot that starts exactly at {@code start}, if there is one. Booking uses this so a patient can only
     * be given a time the provider really offers; the database constraint still has the last word under concurrency.
     */
    @Transactional(readOnly = true)
    public Optional<Slot> findFreeSlot(UUID providerId, Instant start) {
        LocalDate date = start.atZone(ClinicTime.ZONE).toLocalDate();
        return compute(providerId, date, date).get(date).stream().filter(s -> s.start().equals(start)).findFirst();
    }

    /**
     * The first slot today that is free and has not finished yet (so one already in progress counts), for a patient
     * who walks in without a booking. Empty when the provider has nothing left today.
     */
    @Transactional(readOnly = true)
    public Optional<Slot> findWalkInSlot(UUID providerId, Instant now) {
        LocalDate date = now.atZone(ClinicTime.ZONE).toLocalDate();
        Instant rangeStart = date.atStartOfDay(ClinicTime.ZONE).toInstant();
        Instant rangeEnd = date.plusDays(1).atStartOfDay(ClinicTime.ZONE).toInstant();
        return SlotCalculator.slotsOn(date, hours.findByProviderIdOrderByWeekdayAscStartMinuteAsc(providerId),
                        busy(providerId, rangeStart, rangeEnd), Instant.EPOCH)
                .stream().filter(s -> s.end().isAfter(now)).findFirst();
    }

    private List<Busy> busy(UUID providerId, Instant rangeStart, Instant rangeEnd) {
        List<Busy> busy = new ArrayList<>();
        timeOff.findByProviderIdAndStartsAtLessThanAndEndsAtGreaterThan(providerId, rangeEnd, rangeStart)
                .forEach(t -> busy.add(new Busy(t.getStartsAt(), t.getEndsAt())));
        appointments.findByProviderIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
                        providerId, OCCUPYING, rangeEnd, rangeStart)
                .forEach(a -> busy.add(new Busy(a.getStartsAt(), a.getEndsAt())));
        return busy;
    }

    private java.util.TreeMap<LocalDate, List<Slot>> compute(UUID providerId, LocalDate from, LocalDate to) {
        Instant rangeStart = from.atStartOfDay(ClinicTime.ZONE).toInstant();
        Instant rangeEnd = to.plusDays(1).atStartOfDay(ClinicTime.ZONE).toInstant();
        List<ProviderWorkingHours> blocks = hours.findByProviderIdOrderByWeekdayAscStartMinuteAsc(providerId);
        return SlotCalculator.freeSlots(blocks, busy(providerId, rangeStart, rangeEnd), from, to,
                clock.instant().truncatedTo(ChronoUnit.SECONDS));
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new FieldValidationException(List.of(new FieldViolation("to", "The end date must not be before the start date.")));
        }
        if (from.datesUntil(to.plusDays(1)).count() > MAX_DAYS) {
            throw new FieldValidationException(List.of(
                    new FieldViolation("to", "Ask for at most " + MAX_DAYS + " days at a time.")));
        }
    }
}
