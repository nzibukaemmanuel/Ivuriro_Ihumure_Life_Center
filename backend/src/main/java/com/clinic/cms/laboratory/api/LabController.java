package com.clinic.cms.laboratory.api;

import com.clinic.cms.laboratory.application.LabOrderView;
import com.clinic.cms.laboratory.application.LabOrderView.TestRef;
import com.clinic.cms.laboratory.application.LabService;
import com.clinic.cms.laboratory.domain.LabOrderStatus;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lab tests, orders and results. Each action has its own permission; the server decides who may do what. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class LabController {

    private final LabService service;

    @GetMapping("/lab/tests")
    @PreAuthorize("hasAuthority('LAB_READ')")
    List<TestRef> tests() {
        return service.catalogue();
    }

    @GetMapping("/lab/orders")
    @PreAuthorize("hasAuthority('LAB_READ')")
    List<LabOrderView> worklist(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LabOrderStatus status) {
        return service.worklist(actor(jwt), status);
    }

    @GetMapping("/visits/{visitId}/lab-orders")
    @PreAuthorize("hasAuthority('LAB_READ')")
    List<LabOrderView> forVisit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return service.forVisit(actor(jwt), visitId);
    }

    @PostMapping("/visits/{visitId}/lab-orders")
    @PreAuthorize("hasAuthority('LAB_ORDER')")
    ResponseEntity<LabOrderView> order(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId,
                                       @Valid @RequestBody OrderTestRequest body) {
        return ResponseEntity.status(201).body(service.order(actor(jwt), visitId, body.testId(), body.priority(), body.note()));
    }

    @PostMapping("/lab/orders/{id}/collect")
    @PreAuthorize("hasAuthority('LAB_COLLECT')")
    LabOrderView collect(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return service.collect(actor(jwt), id, body.version());
    }

    @PostMapping("/lab/orders/{id}/result")
    @PreAuthorize("hasAuthority('LAB_RESULT')")
    LabOrderView result(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ResultRequest body) {
        return service.recordResult(actor(jwt), id, body.version(), body.value(), body.abnormal(), body.comment());
    }

    @PostMapping("/lab/orders/{id}/verify")
    @PreAuthorize("hasAuthority('LAB_VERIFY')")
    LabOrderView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return service.verify(actor(jwt), id, body.version());
    }

    @PostMapping("/lab/orders/{id}/cancel")
    @PreAuthorize("hasAuthority('LAB_ORDER')")
    LabOrderView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody CancelOrderRequest body) {
        return service.cancel(actor(jwt), id, body.version(), body.reason());
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
