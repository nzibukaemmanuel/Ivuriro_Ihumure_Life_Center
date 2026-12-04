package com.clinic.cms.appointment.api;

import com.clinic.cms.appointment.application.AppointmentService;
import com.clinic.cms.appointment.application.AppointmentView;
import com.clinic.cms.appointment.application.QueueView;
import com.clinic.cms.appointment.domain.AppointmentStatus;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Appointments. Reading needs APPOINTMENT_READ; booking needs APPOINTMENT_WRITE. */
@RestController
@RequestMapping("/api/v1/appointments")
@RequiredArgsConstructor
class AppointmentController {

    private final AppointmentService service;

    @PostMapping
    @PreAuthorize("hasAuthority('APPOINTMENT_WRITE')")
    ResponseEntity<AppointmentView> book(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BookAppointmentRequest body) {
        AppointmentView created = service.book(actor(jwt), body.patientId(), body.providerId(), body.startsAt(), body.reason());
        return ResponseEntity.created(URI.create("/api/v1/appointments/" + created.id())).body(created);
    }

    /** One clinic day for the desk (default today): waiting patients first, then expected, then finished. */
    @GetMapping
    @PreAuthorize("hasAuthority('APPOINTMENT_READ')")
    QueueView queue(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate date,
                    @RequestParam(required = false) UUID providerId, @RequestParam(required = false) AppointmentStatus status) {
        return service.queue(actor(jwt), date, providerId, status);
    }

    @PostMapping("/walk-in")
    @PreAuthorize("hasAuthority('APPOINTMENT_CHECKIN')")
    ResponseEntity<AppointmentView> walkIn(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WalkInRequest body) {
        AppointmentView created = service.addWalkIn(actor(jwt), body.patientId(), body.providerId(), body.reason());
        return ResponseEntity.created(URI.create("/api/v1/appointments/" + created.id())).body(created);
    }

    @PostMapping("/{id}/check-in")
    @PreAuthorize("hasAuthority('APPOINTMENT_CHECKIN')")
    AppointmentView checkIn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody CheckInRequest body) {
        return service.checkIn(actor(jwt), id, body.version());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENT_READ')")
    AppointmentView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(actor(jwt), id);
    }

    @PostMapping("/{id}/reschedule")
    @PreAuthorize("hasAuthority('APPOINTMENT_WRITE')")
    AppointmentView reschedule(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                               @Valid @RequestBody RescheduleRequest body) {
        return service.reschedule(actor(jwt), id, body.version(), body.providerId(), body.startsAt());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('APPOINTMENT_WRITE')")
    AppointmentView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                           @Valid @RequestBody CancelAppointmentRequest body) {
        return service.cancel(actor(jwt), id, body.version(), body.reason());
    }

    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasAuthority('APPOINTMENT_CHECKIN')")
    AppointmentView noShow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody NoShowRequest body) {
        return service.markNoShow(actor(jwt), id, body.version());
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
