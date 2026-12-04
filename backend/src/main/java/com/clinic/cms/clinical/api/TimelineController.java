package com.clinic.cms.clinical.api;

import com.clinic.cms.clinical.application.TimelineService;
import com.clinic.cms.clinical.application.TimelineView;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A patient's medical history across visits. Needs CLINICAL_READ. */
@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
class TimelineController {

    private final TimelineService service;

    @GetMapping("/{patientId}/timeline")
    @PreAuthorize("hasAuthority('CLINICAL_READ')")
    TimelineView timeline(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId) {
        return service.forPatient(UUID.fromString(jwt.getSubject()), patientId);
    }
}
