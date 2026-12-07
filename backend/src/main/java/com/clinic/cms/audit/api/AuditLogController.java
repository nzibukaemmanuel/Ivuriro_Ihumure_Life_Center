package com.clinic.cms.audit.api;

import com.clinic.cms.audit.application.AuditFilter;
import com.clinic.cms.audit.application.AuditFilterOptions;
import com.clinic.cms.audit.application.AuditLogView;
import com.clinic.cms.audit.application.AuditQueryService;
import com.clinic.cms.common.api.PageResponse;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only. There is deliberately no endpoint (and no database privilege) to change or delete entries. */
@RestController
@RequestMapping("/api/v1/audit-logs")
@RequiredArgsConstructor
class AuditLogController {

    private final AuditQueryService service;

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    PageResponse<AuditLogView> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) UUID actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @PageableDefault(size = 50, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable pageable) {
        AuditFilter filter = new AuditFilter(actorId, action, entityType, entityId, from, to);
        return PageResponse.from(service.search(filter, pageable, UUID.fromString(jwt.getSubject())));
    }

    @GetMapping("/filters")
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    AuditFilterOptions filters() {
        return service.options();
    }
}
