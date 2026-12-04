package com.clinic.cms.appointment.api;

import com.clinic.cms.appointment.application.AppointmentService;
import com.clinic.cms.appointment.application.AppointmentView;
import jakarta.validation.Valid;
import java.net.URI;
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

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('APPOINTMENT_READ')")
    AppointmentView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(actor(jwt), id);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
