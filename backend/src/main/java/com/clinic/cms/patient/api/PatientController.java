package com.clinic.cms.patient.api;

import com.clinic.cms.patient.application.PatientService;
import com.clinic.cms.patient.application.PatientView;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Patient registration and details. Every method is permission-checked on the server. */
@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
class PatientController {

    private final PatientService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PATIENT_WRITE')")
    ResponseEntity<PatientView> register(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PatientRequest body) {
        PatientView created = service.register(actor(jwt), body.toDetails(), body.confirmed());
        return ResponseEntity.created(URI.create("/api/v1/patients/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PATIENT_WRITE')")
    PatientView update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                       @Valid @RequestBody UpdatePatientRequest body) {
        return service.update(actor(jwt), id, body.version(), body.toDetails());
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
