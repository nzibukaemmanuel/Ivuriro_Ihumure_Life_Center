package com.clinic.cms.billing.api;

import com.clinic.cms.billing.application.AccountView;
import com.clinic.cms.billing.application.BillingService;
import com.clinic.cms.billing.application.DebtorsView;
import com.clinic.cms.billing.application.EntryView;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Patient accounts. Reading needs BILLING_READ; recording anything needs BILLING_WRITE (the accountant). */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
class BillingController {

    private final BillingService service;

    @GetMapping("/debtors")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    DebtorsView debtors(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size) {
        return service.debtors(actor(jwt), page, size);
    }

    @GetMapping("/patients/{patientId}")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    AccountView account(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId) {
        return service.account(actor(jwt), patientId);
    }

    @PostMapping("/patients/{patientId}/charges")
    @PreAuthorize("hasAuthority('BILLING_WRITE')")
    ResponseEntity<EntryView> charge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                     @Valid @RequestBody ChargeRequest body) {
        EntryView created = service.addCharge(actor(jwt), patientId, body.amountUgx(), body.description());
        return ResponseEntity.created(URI.create("/api/v1/billing/patients/" + patientId)).body(created);
    }

    @PostMapping("/patients/{patientId}/payments")
    @PreAuthorize("hasAuthority('BILLING_WRITE')")
    ResponseEntity<EntryView> pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                  @Valid @RequestBody PaymentRequest body) {
        EntryView created = service.recordPayment(actor(jwt), patientId, body.amountUgx(), body.method(), body.reference());
        return ResponseEntity.created(URI.create("/api/v1/billing/patients/" + patientId)).body(created);
    }

    @PostMapping("/entries/{entryId}/reverse")
    @PreAuthorize("hasAuthority('BILLING_WRITE')")
    ResponseEntity<EntryView> reverse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID entryId,
                                      @Valid @RequestBody ReverseRequest body) {
        return ResponseEntity.status(201).body(service.reverse(actor(jwt), entryId, body.reason()));
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
