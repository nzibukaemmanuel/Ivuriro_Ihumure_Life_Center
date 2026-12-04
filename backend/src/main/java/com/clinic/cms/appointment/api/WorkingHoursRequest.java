package com.clinic.cms.appointment.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The complete weekly schedule. Times are clinic-local "HH:mm"; an empty list clears the schedule. */
record WorkingHoursRequest(@NotNull @Size(max = 28) List<@NotNull @Valid Block> blocks) {

    /** Wrapper types so a missing field is reported as a field problem, not a malformed request. */
    record Block(@Size(max = 12) String day, @Size(max = 8) String start, @Size(max = 8) String end,
                 Integer slotMinutes) { }
}
