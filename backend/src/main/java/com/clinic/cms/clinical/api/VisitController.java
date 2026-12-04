package com.clinic.cms.clinical.api;

import com.clinic.cms.clinical.application.VisitService;
import com.clinic.cms.clinical.application.VisitView;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

/** Visits and nursing assessments. Reading needs CLINICAL_READ (nurses and doctors); recording vitals needs TRIAGE_WRITE. */
@RestController
@RequestMapping("/api/v1/visits")
@RequiredArgsConstructor
class VisitController {

    private final VisitService service;

    @GetMapping
    @PreAuthorize("hasAuthority('CLINICAL_READ')")
    List<VisitView> day(@AuthenticationPrincipal Jwt jwt,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.day(actor(jwt), date);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CLINICAL_READ')")
    VisitView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(actor(jwt), id);
    }

    @PostMapping("/{id}/assessments")
    @PreAuthorize("hasAuthority('TRIAGE_WRITE')")
    ResponseEntity<VisitView> assess(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                     @Valid @RequestBody AssessmentRequest body) {
        VisitView view = service.recordAssessment(actor(jwt), id, body.readings(), body.chiefComplaint(), body.priority(), body.note());
        return ResponseEntity.status(201).body(view);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
