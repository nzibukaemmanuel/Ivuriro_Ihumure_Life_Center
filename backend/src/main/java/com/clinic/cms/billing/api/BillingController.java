package com.clinic.cms.billing.api;

import com.clinic.cms.billing.application.AccountView;
import com.clinic.cms.billing.application.BillingService;
import com.clinic.cms.billing.application.BillingSummaryService;
import com.clinic.cms.billing.application.CashUpView;
import com.clinic.cms.billing.application.CreditNoteView;
import com.clinic.cms.billing.application.StatementView;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import com.clinic.cms.billing.application.DebtorsView;
import com.clinic.cms.billing.application.PriceService;
import com.clinic.cms.billing.application.PriceView;
import com.clinic.cms.billing.application.EntryView;
import com.clinic.cms.billing.application.InvoiceView;
import com.clinic.cms.billing.application.ReceiptView;
import com.clinic.cms.billing.application.VisitOption;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Patient accounts. Reading needs BILLING_READ; recording anything needs BILLING_WRITE (the accountant). */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
class BillingController {

    private final BillingService service;
    private final PriceService prices;
    private final BillingSummaryService summaries;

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
        EntryView created = service.addCharge(actor(jwt), patientId, body.amountUgx(), body.description(), body.visitId());
        return ResponseEntity.created(URI.create("/api/v1/billing/patients/" + patientId)).body(created);
    }

    @GetMapping("/patients/{patientId}/visits")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    List<VisitOption> visits(@PathVariable UUID patientId) {
        return service.visitOptions(patientId);
    }

    @GetMapping("/entries/{entryId}/receipt")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    ReceiptView receipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID entryId) {
        return service.receipt(actor(jwt), entryId);
    }

    @GetMapping("/entries/{entryId}/credit-note")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    CreditNoteView creditNote(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID entryId) {
        return service.creditNote(actor(jwt), entryId);
    }

    @GetMapping("/cash-up")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    CashUpView cashUp(@AuthenticationPrincipal Jwt jwt, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return summaries.cashUp(actor(jwt), date);
    }

    @GetMapping("/patients/{patientId}/statement")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    StatementView statement(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId) {
        return summaries.statement(actor(jwt), patientId);
    }

    @GetMapping("/prices")
    @PreAuthorize("hasAuthority('PRICE_READ')")
    List<PriceView> prices() {
        return prices.list();
    }

    @GetMapping("/prices/{priceId}/history")
    @PreAuthorize("hasAuthority('PRICE_READ')")
    List<com.clinic.cms.billing.application.PriceChangeView> priceHistory(@PathVariable UUID priceId) {
        return prices.history(priceId);
    }

    @PutMapping("/prices/{priceId}")
    @PreAuthorize("hasAuthority('PRICE_WRITE')")
    PriceView setPrice(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID priceId, @Valid @RequestBody PriceRequest body) {
        return prices.update(actor(jwt), priceId, body.priceUgx());
    }

    @GetMapping("/visits/{visitId}/invoice")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    InvoiceView invoice(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return service.invoice(actor(jwt), visitId);
    }

    @PostMapping("/visits/{visitId}/invoice")
    @PreAuthorize("hasAuthority('BILLING_WRITE')")
    InvoiceView issueInvoice(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return service.issueInvoice(actor(jwt), visitId);
    }

    @PostMapping("/patients/{patientId}/payments")
    @PreAuthorize("hasAnyAuthority('BILLING_WRITE', 'PAYMENT_WRITE')")
    ResponseEntity<EntryView> pay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                  @Valid @RequestBody PaymentRequest body) {
        EntryView created = service.recordPayment(actor(jwt), patientId, body.amountUgx(), body.method(), body.reference());
        return ResponseEntity.created(URI.create("/api/v1/billing/patients/" + patientId)).body(created);
    }

    @PostMapping("/patients/{patientId}/refunds")
    @PreAuthorize("hasAuthority('BILLING_WRITE')")
    ResponseEntity<EntryView> refund(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID patientId,
                                     @Valid @RequestBody RefundRequest body) {
        EntryView created = service.refund(actor(jwt), patientId, body.amountUgx(), body.method(), body.reference(), body.reason());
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
