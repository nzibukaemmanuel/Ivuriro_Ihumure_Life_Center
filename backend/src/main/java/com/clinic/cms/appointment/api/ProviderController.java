package com.clinic.cms.appointment.api;

import com.clinic.cms.appointment.application.AvailabilityService;
import com.clinic.cms.appointment.application.AvailabilityView;
import com.clinic.cms.appointment.application.ProviderView;
import com.clinic.cms.appointment.application.ScheduleService;
import com.clinic.cms.appointment.application.ScheduleView;
import com.clinic.cms.appointment.application.TimeOffView;
import com.clinic.cms.appointment.application.WorkingBlockInput;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Providers and their schedules. Reading needs SCHEDULE_READ; changing hours or time off needs SCHEDULE_WRITE. */
@RestController
@RequestMapping("/api/v1/providers")
@RequiredArgsConstructor
class ProviderController {

    private final ScheduleService service;
    private final AvailabilityService availability;

    @GetMapping
    @PreAuthorize("hasAuthority('SCHEDULE_READ')")
    List<ProviderView> providers() {
        return service.listProviders();
    }

    @GetMapping("/{providerId}/schedule")
    @PreAuthorize("hasAuthority('SCHEDULE_READ')")
    ScheduleView schedule(@PathVariable UUID providerId) {
        return service.schedule(providerId);
    }

    /** Free slots per clinic-local date, from and to inclusive (yyyy-MM-dd, at most 31 days). */
    @GetMapping("/{providerId}/availability")
    @PreAuthorize("hasAuthority('SCHEDULE_READ')")
    AvailabilityView availability(@PathVariable UUID providerId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return availability.availability(providerId, from, to);
    }

    @PutMapping("/{providerId}/working-hours")
    @PreAuthorize("hasAuthority('SCHEDULE_WRITE')")
    ScheduleView replaceWorkingHours(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID providerId,
                                     @Valid @RequestBody WorkingHoursRequest body) {
        List<WorkingBlockInput> blocks = body.blocks().stream()
                .map(b -> new WorkingBlockInput(b.day(), b.start(), b.end(), b.slotMinutes()))
                .toList();
        return service.replaceWorkingHours(actor(jwt), providerId, blocks);
    }

    @PostMapping("/{providerId}/time-off")
    @PreAuthorize("hasAuthority('SCHEDULE_WRITE')")
    ResponseEntity<TimeOffView> addTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID providerId,
                                           @Valid @RequestBody TimeOffRequest body) {
        TimeOffView created = service.addTimeOff(actor(jwt), providerId, body.startsAt(), body.endsAt(), body.reason());
        return ResponseEntity.created(URI.create("/api/v1/providers/" + providerId + "/schedule")).body(created);
    }

    @DeleteMapping("/{providerId}/time-off/{timeOffId}")
    @PreAuthorize("hasAuthority('SCHEDULE_WRITE')")
    ResponseEntity<Void> removeTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID providerId,
                                       @PathVariable UUID timeOffId) {
        service.removeTimeOff(actor(jwt), providerId, timeOffId);
        return ResponseEntity.noContent().build();
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
