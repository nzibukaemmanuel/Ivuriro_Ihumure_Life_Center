package com.clinic.cms.patient.api;

import com.clinic.cms.patient.application.ConsentSummary;
import com.clinic.cms.patient.application.PatientConsentService;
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

/** Consent history. There is no update or delete: a change of mind is a new entry. */
@RestController
@RequestMapping("/api/v1/patients/{patientId}/consents")
@RequiredArgsConstructor
class PatientConsentController {

    private final PatientConsentService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PATIENT_READ')")
    ConsentSummary get(@PathVariable UUID patientId) {
        return service.get(patientId);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CONSENT_WRITE')")
    ResponseEntity<ConsentSummary> record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                          @Valid @RequestBody ConsentRequest body) {
        ConsentSummary summary = service.record(UUID.fromString(jwt.getSubject()), patientId, body.consentType(),
                body.granted(), body.givenBy(), body.note());
        return ResponseEntity.created(URI.create("/api/v1/patients/" + patientId + "/consents")).body(summary);
    }
}
