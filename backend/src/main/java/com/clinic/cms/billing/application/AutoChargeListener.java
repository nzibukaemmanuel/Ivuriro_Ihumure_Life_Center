package com.clinic.cms.billing.application;

import com.clinic.cms.billing.domain.BillingEntry;
import com.clinic.cms.billing.infrastructure.BillingEntryRepository;
import com.clinic.cms.clinical.application.ClinicalEvent;
import com.clinic.cms.clinical.application.VisitLookup;
import com.clinic.cms.laboratory.application.LabEvent;
import com.clinic.cms.pharmacy.application.PharmacyEvent;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Puts a charge on the visit when a consultation is finished, a lab result is verified or a medicine is dispensed,
 * using the price list. It runs inside the clinical action's own transaction, so it must never throw: every case
 * that could fail (no price, invoice already issued, already charged) is checked first and simply skipped.
 * The Accountant can reverse a wrong automatic charge like any other, which gives a credit note.
 */
@Component
@RequiredArgsConstructor
class AutoChargeListener {

    private final PriceService prices;
    private final VisitLookup visits;
    private final BillingEntryRepository entries;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    @Value("${cms.billing.auto-charges:true}")
    private boolean enabled;

    @EventListener
    void on(ClinicalEvent.ConsultationCompleted e) {
        if (e.feeUgx() != null) {
            // The doctor set this patient's fee, so it replaces the price list; 0 means the visit is not charged.
            charge(e.visitId(), e.feeUgx(), "Consultation fee", "CONSULT:" + e.consultationId());
            return;
        }
        prices.find("CONSULTATION", "GENERAL")
                .ifPresent(p -> charge(e.visitId(), p.priceUgx(), p.label(), "CONSULT:" + e.consultationId()));
    }

    @EventListener
    void on(LabEvent.Verified e) {
        prices.find("LAB", e.testCode())
                .ifPresent(p -> charge(e.visitId(), p.priceUgx(), p.label(), "LAB:" + e.orderId()));
    }

    @EventListener
    void on(PharmacyEvent.Dispensed e) {
        prices.find("MEDICINE", e.drugCode()).ifPresent(p -> charge(e.visitId(), p.priceUgx() * e.quantity(),
                p.label() + " x " + e.quantity(), "RX:" + e.itemId()));
    }

    private void charge(UUID visitId, long amountUgx, String description, String sourceRef) {
        if (!enabled || visitId == null || amountUgx < 1 || amountUgx > BillingService.MAX_AMOUNT_UGX) {
            return;
        }
        var visit = visits.find(visitId).orElse(null);
        if (visit == null) {
            return;
        }
        // Same lock the accountant's own changes take, so two things at once cannot both pass the checks below.
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:id, 0))").param("id", visit.patientId().toString())
                .query((rs, n) -> 1).list();
        boolean invoiced = jdbc.sql("select count(*) from invoices where visit_id = :v").param("v", visitId)
                .query(Long.class).single() > 0;
        boolean already = jdbc.sql("select count(*) from billing_entries where source_ref = :r").param("r", sourceRef)
                .query(Long.class).single() > 0;
        if (invoiced || already) {
            return;
        }
        String text = description.length() > 200 ? description.substring(0, 200) : description;
        BillingEntry saved = entries.saveAndFlush(
                BillingEntry.automaticCharge(visit.patientId(), visitId, amountUgx, text, sourceRef));
        events.publishEvent(new BillingEvent.ChargeAdded(null, saved.getId(), visit.patientId(), amountUgx));
    }
}
