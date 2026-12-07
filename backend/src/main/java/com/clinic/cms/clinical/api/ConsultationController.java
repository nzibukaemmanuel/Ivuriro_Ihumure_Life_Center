package com.clinic.cms.clinical.api;

import com.clinic.cms.clinical.application.ConsultationService;
import com.clinic.cms.clinical.application.ConsultationView;
import com.clinic.cms.clinical.application.ConsultationView.DiagnosisView;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The doctor's note. Reading needs CLINICAL_READ; writing needs CONSULT_WRITE and being the visit's own doctor. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class ConsultationController {

    private final ConsultationService service;

    @GetMapping("/visits/{visitId}/consultation")
    @PreAuthorize("hasAuthority('CLINICAL_READ')")
    ConsultationView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return service.get(actor(jwt), visitId);
    }

    @PostMapping("/visits/{visitId}/consultation/start")
    @PreAuthorize("hasAuthority('CONSULT_WRITE')")
    ResponseEntity<ConsultationView> start(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return ResponseEntity.status(201).body(service.start(actor(jwt), visitId));
    }

    @PutMapping("/visits/{visitId}/consultation")
    @PreAuthorize("hasAuthority('CONSULT_WRITE')")
    ConsultationView save(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId,
                          @Valid @RequestBody SaveConsultationRequest body) {
        return service.saveDraft(actor(jwt), visitId, body.version(), body.history(), body.examination(), body.plan(),
                body.diagnosisInputs());
    }

    @PostMapping("/visits/{visitId}/consultation/complete")
    @PreAuthorize("hasAuthority('CONSULT_WRITE')")
    ConsultationView complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId,
                              @Valid @RequestBody CompleteConsultationRequest body) {
        return service.complete(actor(jwt), visitId, body.version(), body.feeUgx());
    }

    @PostMapping("/visits/{visitId}/consultation/addenda")
    @PreAuthorize("hasAuthority('CONSULT_WRITE')")
    ResponseEntity<ConsultationView> addendum(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId,
                                              @Valid @RequestBody AddendumRequest body) {
        return ResponseEntity.status(201).body(service.addAddendum(actor(jwt), visitId, body.text()));
    }

    @GetMapping("/diagnosis-codes")
    @PreAuthorize("hasAuthority('CLINICAL_READ')")
    List<DiagnosisView> codes(@RequestParam(defaultValue = "") String search) {
        return service.searchCodes(search);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
