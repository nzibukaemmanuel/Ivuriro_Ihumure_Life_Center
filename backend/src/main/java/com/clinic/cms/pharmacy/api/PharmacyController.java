package com.clinic.cms.pharmacy.api;

import com.clinic.cms.pharmacy.application.PharmacyService;
import com.clinic.cms.pharmacy.application.PharmacyViews.BatchView;
import com.clinic.cms.pharmacy.application.PharmacyViews.DrugView;
import com.clinic.cms.pharmacy.application.PharmacyViews.PrescriptionView;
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

/** Medicines, stock and prescriptions. Each action has its own permission; the server decides who may do what. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class PharmacyController {

    private final PharmacyService service;

    @GetMapping("/pharmacy/drugs")
    @PreAuthorize("hasAuthority('PHARMACY_READ')")
    List<DrugView> drugs() {
        return service.drugs();
    }

    @GetMapping("/pharmacy/drugs/{id}/batches")
    @PreAuthorize("hasAuthority('PHARMACY_READ')")
    List<BatchView> batches(@PathVariable UUID id) {
        return service.batches(id);
    }

    @PostMapping("/pharmacy/stock/receive")
    @PreAuthorize("hasAuthority('PHARMACY_STOCK')")
    ResponseEntity<BatchView> receive(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ReceiveStockRequest body) {
        return ResponseEntity.status(201).body(service.receive(actor(jwt), body.drugId(), body.batchNumber(), body.expiryDate(),
                body.quantity(), body.supplier()));
    }

    @PostMapping("/pharmacy/stock/batches/{id}/adjust")
    @PreAuthorize("hasAuthority('PHARMACY_STOCK')")
    BatchView adjust(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody AdjustStockRequest body) {
        return service.adjust(actor(jwt), id, body.delta(), body.reason());
    }

    @GetMapping("/pharmacy/prescriptions")
    @PreAuthorize("hasAuthority('PHARMACY_READ')")
    List<PrescriptionView> worklist(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "false") boolean finished) {
        return service.worklist(actor(jwt), finished);
    }

    @GetMapping("/visits/{visitId}/prescriptions")
    @PreAuthorize("hasAuthority('PHARMACY_READ')")
    List<PrescriptionView> forVisit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId) {
        return service.forVisit(actor(jwt), visitId);
    }

    @PostMapping("/visits/{visitId}/prescriptions")
    @PreAuthorize("hasAuthority('RX_WRITE')")
    ResponseEntity<PrescriptionView> prescribe(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID visitId,
                                               @Valid @RequestBody PrescribeRequest body) {
        return ResponseEntity.status(201).body(service.prescribe(actor(jwt), visitId, body.notes(), body.inputs()));
    }

    @PostMapping("/pharmacy/prescriptions/{id}/cancel")
    @PreAuthorize("hasAuthority('RX_WRITE')")
    PrescriptionView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody CancelPrescriptionRequest body) {
        return service.cancel(actor(jwt), id, body.reason());
    }

    @PostMapping("/pharmacy/prescription-items/{id}/dispense")
    @PreAuthorize("hasAuthority('PHARMACY_DISPENSE')")
    PrescriptionView dispense(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.dispense(actor(jwt), id);
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
