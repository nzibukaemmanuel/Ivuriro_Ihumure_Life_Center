package com.clinic.cms.appointment.application;

import com.clinic.cms.appointment.domain.AppointmentStatus;
import com.clinic.cms.appointment.domain.ProviderTimeOff;
import com.clinic.cms.appointment.domain.ProviderWorkingHours;
import com.clinic.cms.appointment.infrastructure.AppointmentRepository;
import com.clinic.cms.appointment.infrastructure.ProviderTimeOffRepository;
import com.clinic.cms.appointment.infrastructure.ProviderWorkingHoursRepository;
import com.clinic.cms.common.api.ApiError.FieldViolation;
import com.clinic.cms.common.error.BusinessRuleException;
import com.clinic.cms.common.error.FieldValidationException;
import com.clinic.cms.common.error.NotFoundException;
import com.clinic.cms.user.application.StaffDirectory;
import com.clinic.cms.user.application.StaffMember;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who can be booked, and when: weekly working hours and time off for each provider. */
@Service
@RequiredArgsConstructor
public class ScheduleService {

    /** Providers are staff with the Doctor role. */
    public static final String PROVIDER_ROLE = "DOCTOR";
    static final int MAX_BLOCKS = 28;
    static final int MIN_SLOT = 5;
    static final int MAX_SLOT = 120;
    static final Duration MAX_TIME_OFF = Duration.ofDays(366);
    private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Set<AppointmentStatus> BOOKED = Set.of(AppointmentStatus.SCHEDULED, AppointmentStatus.CHECKED_IN);

    private final StaffDirectory staff;
    private final ProviderWorkingHoursRepository hours;
    private final ProviderTimeOffRepository timeOff;
    private final AppointmentRepository appointments;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public List<ProviderView> listProviders() {
        return staff.activeWithRole(PROVIDER_ROLE).stream().map(m -> new ProviderView(m.id(), m.fullName())).toList();
    }

    @Transactional(readOnly = true)
    public ScheduleView schedule(UUID providerId) {
        return view(provider(providerId));
    }

    /** Replaces the whole weekly schedule in one step. An empty list means the provider has no bookable hours. */
    @Transactional
    public ScheduleView replaceWorkingHours(UUID actorId, UUID providerId, List<WorkingBlockInput> blocks) {
        StaffMember provider = activeProvider(providerId);
        List<ProviderWorkingHours> rows = validate(actorId, providerId, blocks);

        hours.deleteByProviderId(providerId);
        hours.flush(); // remove the old blocks before inserting, or the overlap constraint would see both
        hours.saveAll(rows);
        events.publishEvent(new ScheduleEvent.WorkingHoursReplaced(actorId, providerId, rows.size()));
        return view(provider);
    }

    @Transactional
    public TimeOffView addTimeOff(UUID actorId, UUID providerId, Instant startsAt, Instant endsAt, String reason) {
        activeProvider(providerId);
        List<FieldViolation> problems = new ArrayList<>();
        if (!endsAt.isAfter(startsAt)) {
            problems.add(new FieldViolation("endsAt", "The end must be after the start."));
        } else if (Duration.between(startsAt, endsAt).compareTo(MAX_TIME_OFF) > 0) {
            problems.add(new FieldViolation("endsAt", "Time off can be at most one year long."));
        }
        if (!endsAt.isAfter(Instant.now())) {
            problems.add(new FieldViolation("endsAt", "Time off must end in the future."));
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }

        ProviderTimeOff saved = timeOff.save(new ProviderTimeOff(providerId, startsAt, endsAt, reason, actorId));
        int affected = (int) appointments.countByProviderIdAndStatusInAndStartsAtLessThanAndEndsAtGreaterThan(
                providerId, BOOKED, endsAt, startsAt);
        events.publishEvent(new ScheduleEvent.TimeOffAdded(actorId, providerId, saved.getId(), affected));
        return timeOffView(saved, affected);
    }

    @Transactional
    public void removeTimeOff(UUID actorId, UUID providerId, UUID timeOffId) {
        provider(providerId);
        ProviderTimeOff row = timeOff.findByIdAndProviderId(timeOffId, providerId)
                .orElseThrow(() -> new NotFoundException("Time off not found"));
        timeOff.delete(row);
        events.publishEvent(new ScheduleEvent.TimeOffRemoved(actorId, providerId, timeOffId));
    }

    private List<ProviderWorkingHours> validate(UUID actorId, UUID providerId, List<WorkingBlockInput> blocks) {
        if (blocks.size() > MAX_BLOCKS) {
            throw new FieldValidationException(List.of(new FieldViolation("blocks", "At most " + MAX_BLOCKS + " blocks.")));
        }
        List<FieldViolation> problems = new ArrayList<>();
        List<ProviderWorkingHours> rows = new ArrayList<>();
        List<int[]> spans = new ArrayList<>(); // {index, weekday, start, end}

        for (int i = 0; i < blocks.size(); i++) {
            WorkingBlockInput b = blocks.get(i);
            String at = "blocks[" + i + "].";
            DayOfWeek day = parseDay(b.day());
            LocalTime start = parseTime(b.start());
            LocalTime end = parseTime(b.end());
            Integer slot = b.slotMinutes();
            boolean ok = true;
            if (day == null) {
                problems.add(new FieldViolation(at + "day", "Choose a day of the week."));
                ok = false;
            }
            if (start == null) {
                problems.add(new FieldViolation(at + "start", "Enter the start time as HH:mm, for example 08:00."));
                ok = false;
            }
            if (end == null) {
                problems.add(new FieldViolation(at + "end", "Enter the end time as HH:mm, for example 17:00."));
                ok = false;
            }
            if (slot == null || slot < MIN_SLOT || slot > MAX_SLOT) {
                problems.add(new FieldViolation(at + "slotMinutes",
                        "Appointment length must be between " + MIN_SLOT + " and " + MAX_SLOT + " minutes."));
                ok = false;
            }
            if (!ok) {
                continue;
            }
            int s = start.getHour() * 60 + start.getMinute();
            int e = end.getHour() * 60 + end.getMinute();
            if (e <= s) {
                problems.add(new FieldViolation(at + "end", "The end time must be after the start time."));
            } else if ((e - s) % slot != 0) {
                problems.add(new FieldViolation(at + "end",
                        "The block must hold a whole number of " + slot + "-minute appointments."));
            } else {
                rows.add(new ProviderWorkingHours(providerId, day, start, end, slot, actorId));
                spans.add(new int[] {i, day.getValue(), s, e});
            }
        }

        spans.sort(Comparator.<int[]>comparingInt(a -> a[1]).thenComparingInt(a -> a[2]));
        for (int k = 1; k < spans.size(); k++) {
            int[] prev = spans.get(k - 1);
            int[] cur = spans.get(k);
            if (prev[1] == cur[1] && cur[2] < prev[3]) {
                problems.add(new FieldViolation("blocks[" + cur[0] + "].start",
                        "This block overlaps another block on the same day."));
            }
        }
        if (!problems.isEmpty()) {
            throw new FieldValidationException(problems);
        }
        return rows;
    }

    private StaffMember provider(UUID id) {
        return staff.findWithRole(id, PROVIDER_ROLE).orElseThrow(() -> new NotFoundException("Provider not found"));
    }

    private StaffMember activeProvider(UUID id) {
        StaffMember m = provider(id);
        if (!m.active()) {
            throw new BusinessRuleException("PROVIDER_INACTIVE", "This provider account is deactivated");
        }
        return m;
    }

    private ScheduleView view(StaffMember provider) {
        List<WorkingBlockView> blocks = hours.findByProviderIdOrderByWeekdayAscStartMinuteAsc(provider.id()).stream()
                .map(h -> new WorkingBlockView(h.day().name(), clock(h.getStartMinute()), clock(h.getEndMinute()),
                        h.getSlotMinutes()))
                .toList();
        List<TimeOffView> off = timeOff.findByProviderIdAndEndsAtAfterOrderByStartsAt(provider.id(), Instant.now())
                .stream().map(t -> timeOffView(t, null)).toList();
        return new ScheduleView(new ProviderView(provider.id(), provider.fullName()), blocks, off);
    }

    private static TimeOffView timeOffView(ProviderTimeOff t, Integer affected) {
        return new TimeOffView(t.getId(), t.getStartsAt(), t.getEndsAt(), t.getReason(), affected);
    }

    private static String clock(int minute) {
        return String.format("%02d:%02d", minute / 60, minute % 60);
    }

    private static DayOfWeek parseDay(String s) {
        if (s == null) {
            return null;
        }
        try {
            return DayOfWeek.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static LocalTime parseTime(String s) {
        return s != null && HH_MM.matcher(s.trim()).matches() ? LocalTime.parse(s.trim()) : null;
    }
}
