package com.clinic.cms.audit.api;

import com.clinic.cms.audit.application.AuditService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exports are made in the browser from rows the person could already see, so the server cannot stop or see them.
 * It can still keep a record that one happened: who, from which screen, in what format and how many rows.
 */
@RestController
@RequestMapping("/api/v1/audit-exports")
@RequiredArgsConstructor
class ExportAuditController {

    private final AuditService audit;

    @PostMapping
    @PreAuthorize("isAuthenticated() and !hasAuthority('PASSWORD_CHANGE_REQUIRED')")
    ResponseEntity<Void> record(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ExportRequest body) {
        audit.record("DATA_EXPORTED", UUID.fromString(jwt.getSubject()), "EXPORT", null, null,
                Map.of("screen", body.screen(), "format", body.format(), "rows", Integer.toString(body.rows())));
        return ResponseEntity.noContent().build();
    }
}
