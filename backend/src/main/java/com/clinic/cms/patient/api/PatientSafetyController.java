package com.clinic.cms.patient.api;

import com.clinic.cms.patient.application.AlertView;
import com.clinic.cms.patient.application.AllergyView;
import com.clinic.cms.patient.application.PatientSafetyService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Allergies and alerts on a patient. Reading needs PATIENT_READ; changing needs ALLERGY_WRITE (clinicians). */
@RestController
@RequestMapping("/api/v1/patients/{patientId}")
@RequiredArgsConstructor
class PatientSafetyController {

    private final PatientSafetyService service;

    @GetMapping("/allergies")
    @PreAuthorize("hasAuthority('PATIENT_READ')")
    List<AllergyView> allergies(@PathVariable UUID patientId) {
        return service.listAllergies(patientId);
    }

    @PostMapping("/allergies")
    @PreAuthorize("hasAuthority('ALLERGY_WRITE')")
    ResponseEntity<AllergyView> addAllergy(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                           @Valid @RequestBody AllergyRequest body) {
        AllergyView created = service.addAllergy(actor(jwt), patientId, body.substance(), body.reaction(),
                body.severity(), body.notedOn());
        return ResponseEntity.created(URI.create("/api/v1/patients/" + patientId + "/allergies")).body(created);
    }

    @PutMapping("/allergies/{allergyId}")
    @PreAuthorize("hasAuthority('ALLERGY_WRITE')")
    AllergyView updateAllergy(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                              @PathVariable UUID allergyId, @Valid @RequestBody UpdateAllergyRequest body) {
        return service.updateAllergy(actor(jwt), patientId, allergyId, body.version(), body.reaction(),
                body.severity(), body.status());
    }

    @GetMapping("/alerts")
    @PreAuthorize("hasAuthority('PATIENT_READ')")
    List<AlertView> alerts(@PathVariable UUID patientId) {
        return service.listAlerts(patientId);
    }

    @PostMapping("/alerts")
    @PreAuthorize("hasAuthority('ALLERGY_WRITE')")
    ResponseEntity<AlertView> addAlert(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                       @Valid @RequestBody AlertRequest body) {
        AlertView created = service.addAlert(actor(jwt), patientId, body.category(), body.message());
        return ResponseEntity.created(URI.create("/api/v1/patients/" + patientId + "/alerts")).body(created);
    }

    @PutMapping("/alerts/{alertId}")
    @PreAuthorize("hasAuthority('ALLERGY_WRITE')")
    AlertView updateAlert(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                          @PathVariable UUID alertId, @Valid @RequestBody UpdateAlertRequest body) {
        return service.updateAlert(actor(jwt), patientId, alertId, body.version(), body.message(), body.active());
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
