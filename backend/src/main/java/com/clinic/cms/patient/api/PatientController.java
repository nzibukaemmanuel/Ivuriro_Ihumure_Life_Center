package com.clinic.cms.patient.api;

import com.clinic.cms.common.api.PageResponse;
import com.clinic.cms.patient.application.PatientQueryService;
import com.clinic.cms.patient.application.PatientSearch;
import com.clinic.cms.patient.application.PatientService;
import com.clinic.cms.patient.application.PatientSummary;
import com.clinic.cms.patient.domain.PatientStatus;
import com.clinic.cms.patient.application.PatientView;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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

/** Patient registration and details. Every method is permission-checked on the server. */
@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
class PatientController {

    private final PatientService service;
    private final PatientQueryService queries;

    @GetMapping
    @PreAuthorize("hasAuthority('PATIENT_READ')")
    PageResponse<PatientSummary> search(@AuthenticationPrincipal Jwt jwt,
                                        @RequestParam(required = false) String search,
                                        @RequestParam(required = false) PatientStatus status,
                                        @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate registeredFrom,
                                        @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate registeredTo,
                                        @PageableDefault(size = 20, sort = {"lastName", "firstName"}) Pageable pageable) {
        return PageResponse.from(queries.search(actor(jwt), new PatientSearch(search, status, registeredFrom, registeredTo), pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PATIENT_READ')")
    PatientView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return queries.get(actor(jwt), id);
    }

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

    /** Administrators only (PATIENT_ARCHIVE). Archived patients disappear from everyday lists but are never deleted. */
    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAuthority('PATIENT_ARCHIVE')")
    PatientView archive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                        @Valid @RequestBody ArchivePatientRequest body) {
        return service.archive(actor(jwt), id, body.reason());
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('PATIENT_ARCHIVE')")
    PatientView restore(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.restore(actor(jwt), id);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
