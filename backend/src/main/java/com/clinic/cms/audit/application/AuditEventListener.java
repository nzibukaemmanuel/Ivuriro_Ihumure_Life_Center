package com.clinic.cms.audit.application;

import com.clinic.cms.appointment.application.AppointmentEvent;
import com.clinic.cms.appointment.application.ScheduleEvent;
import com.clinic.cms.billing.application.BillingEvent;
import com.clinic.cms.clinical.application.ClinicalEvent;
import com.clinic.cms.laboratory.application.LabEvent;
import com.clinic.cms.pharmacy.application.PharmacyEvent;
import com.clinic.cms.message.application.MessageEvent;
import com.clinic.cms.report.application.ReportEvent;
import com.clinic.cms.auth.application.AuthEvent;
import com.clinic.cms.patient.application.PatientEvent;
import com.clinic.cms.user.application.UserEvent;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Turns security and administration events into audit rows. Runs synchronously inside the
 * publisher's transaction. Token refreshes are intentionally not recorded: they happen every few
 * minutes per user and would bury the events that matter.
 */
@Component
@RequiredArgsConstructor
class AuditEventListener {

    private static final String USER = "USER";
    private static final String PATIENT = "PATIENT";
    private static final String PROVIDER = "PROVIDER";
    private static final String APPOINTMENT = "APPOINTMENT";
    private static final String BILLING_ENTRY = "BILLING_ENTRY";
    private static final String VISIT = "VISIT";
    private static final String LAB_ORDER = "LAB_ORDER";
    private static final String PRESCRIPTION = "PRESCRIPTION";
    private static final String STOCK_BATCH = "STOCK_BATCH";

    private final AuditService audit;

    @EventListener
    void on(AuthEvent event) {
        switch (event) {
            case AuthEvent.LoginSucceeded e ->
                    audit.record("LOGIN_SUCCEEDED", e.userId(), USER, e.userId(), e.ip(), null);
            case AuthEvent.LoginFailed e ->
                    audit.record("LOGIN_FAILED", null, USER, e.userId(), e.ip(), Map.of("reason", e.reason()));
            case AuthEvent.AccountLocked e ->
                    audit.record("ACCOUNT_LOCKED", null, USER, e.userId(), e.ip(), null);
            case AuthEvent.RefreshReuseDetected e ->
                    audit.record("REFRESH_REUSE_DETECTED", null, USER, e.userId(), null,
                            Map.of("familyId", e.familyId().toString()));
            case AuthEvent.LoggedOut e ->
                    audit.record("LOGOUT", e.userId(), USER, e.userId(), null, null);
            case AuthEvent.PasswordChanged e ->
                    audit.record("PASSWORD_CHANGED", e.userId(), USER, e.userId(), null, null);
            case AuthEvent.SessionRefreshed ignored -> {
                // not audited, see class comment
            }
        }
    }

    @EventListener
    void on(UserEvent event) {
        switch (event) {
            case UserEvent.Created e -> user("USER_CREATED", e.actorId(), e.userId());
            case UserEvent.Updated e -> user("USER_UPDATED", e.actorId(), e.userId());
            case UserEvent.Deactivated e -> user("USER_DEACTIVATED", e.actorId(), e.userId());
            case UserEvent.Activated e -> user("USER_ACTIVATED", e.actorId(), e.userId());
            case UserEvent.PasswordReset e -> user("USER_PASSWORD_RESET", e.actorId(), e.userId());
        }
    }

    @EventListener
    void on(PatientEvent event) {
        switch (event) {
            case PatientEvent.Registered e ->
                    audit.record("PATIENT_REGISTERED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.DuplicateWarningOverridden e ->
                    audit.record("PATIENT_DUPLICATE_WARNING_OVERRIDDEN", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("matches", Integer.toString(e.matchCount())));
            case PatientEvent.Viewed e ->
                    audit.record("PATIENT_VIEWED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Searched e ->
                    audit.record("PATIENT_SEARCHED", e.actorId(), PATIENT, null, null,
                            Map.of("filters", String.join(",", e.filters()),
                                    "results", Integer.toString(e.resultCount())));
            case PatientEvent.AllergyAdded e ->
                    audit.record("ALLERGY_ADDED", e.actorId(), "ALLERGY", e.allergyId(), null,
                            Map.of("patientId", e.patientId().toString()));
            case PatientEvent.AllergyUpdated e ->
                    audit.record("ALLERGY_UPDATED", e.actorId(), "ALLERGY", e.allergyId(), null,
                            Map.of("patientId", e.patientId().toString(), "status", e.status()));
            case PatientEvent.AlertAdded e ->
                    audit.record("ALERT_ADDED", e.actorId(), "ALERT", e.alertId(), null,
                            Map.of("patientId", e.patientId().toString()));
            case PatientEvent.AlertUpdated e ->
                    audit.record("ALERT_UPDATED", e.actorId(), "ALERT", e.alertId(), null,
                            Map.of("patientId", e.patientId().toString(), "active", Boolean.toString(e.active())));
            case PatientEvent.ConsentRecorded e ->
                    audit.record("CONSENT_RECORDED", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("type", e.type(), "granted", Boolean.toString(e.granted())));
            case PatientEvent.Archived e ->
                    audit.record("PATIENT_ARCHIVED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Restored e ->
                    audit.record("PATIENT_RESTORED", e.actorId(), PATIENT, e.patientId(), null, null);
            case PatientEvent.Updated e ->
                    audit.record("PATIENT_UPDATED", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("fields", String.join(",", e.changedFields())));
        }
    }

    @EventListener
    void on(ScheduleEvent event) {
        switch (event) {
            case ScheduleEvent.WorkingHoursReplaced e ->
                    audit.record("WORKING_HOURS_REPLACED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("blocks", Integer.toString(e.blockCount())));
            case ScheduleEvent.TimeOffAdded e ->
                    audit.record("TIME_OFF_ADDED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("timeOffId", e.timeOffId().toString(),
                                    "affectedAppointments", Integer.toString(e.affectedAppointments())));
            case ScheduleEvent.TimeOffRemoved e ->
                    audit.record("TIME_OFF_REMOVED", e.actorId(), PROVIDER, e.providerId(), null,
                            Map.of("timeOffId", e.timeOffId().toString()));
        }
    }

    @EventListener
    void on(AppointmentEvent event) {
        switch (event) {
            case AppointmentEvent.Booked e ->
                    audit.record("APPOINTMENT_BOOKED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("patientId", e.patientId().toString(), "providerId", e.providerId().toString(),
                                    "startsAt", e.startsAt().toString()));
            case AppointmentEvent.Viewed e ->
                    audit.record("APPOINTMENT_VIEWED", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.Rescheduled e ->
                    audit.record("APPOINTMENT_RESCHEDULED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("providerId", e.providerId().toString(), "from", e.from().toString(),
                                    "to", e.to().toString()));
            case AppointmentEvent.CheckedIn e ->
                    audit.record("APPOINTMENT_CHECKED_IN", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.WalkInAdded e ->
                    audit.record("WALK_IN_ADDED", e.actorId(), APPOINTMENT, e.appointmentId(), null,
                            Map.of("patientId", e.patientId().toString(), "providerId", e.providerId().toString()));
            case AppointmentEvent.Listed e ->
                    audit.record("APPOINTMENTS_LISTED", e.actorId(), APPOINTMENT, null, null,
                            Map.of("filters", String.join(",", e.filters()), "results", Integer.toString(e.resultCount())));
            case AppointmentEvent.Cancelled e ->
                    audit.record("APPOINTMENT_CANCELLED", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
            case AppointmentEvent.NoShow e ->
                    audit.record("APPOINTMENT_NO_SHOW", e.actorId(), APPOINTMENT, e.appointmentId(), null, null);
        }
    }

    @EventListener
    void on(MessageEvent event) {
        if (event instanceof MessageEvent.Sent e) {
            audit.record("MESSAGE_SENT", e.senderId(), "MESSAGE", e.messageId(), null, Map.of("recipientId", e.recipientId().toString()));
        }
    }

    @EventListener
    void on(ReportEvent event) {
        if (event instanceof ReportEvent.SummaryViewed e) {
            audit.record("REPORT_VIEWED", e.actorId(), "REPORT", null, null,
                    Map.of("from", e.from().toString(), "to", e.to().toString()));
        }
    }

    @EventListener
    void on(BillingEvent event) {
        switch (event) {
            case BillingEvent.ChargeAdded e ->
                    audit.record("CHARGE_ADDED", e.actorId(), BILLING_ENTRY, e.entryId(), null,
                            Map.of("patientId", e.patientId().toString(), "amountUgx", Long.toString(e.amountUgx())));
            case BillingEvent.PaymentRecorded e ->
                    audit.record("PAYMENT_RECORDED", e.actorId(), BILLING_ENTRY, e.entryId(), null,
                            Map.of("patientId", e.patientId().toString(), "amountUgx", Long.toString(e.amountUgx()),
                                    "method", e.method().name()));
            case BillingEvent.RefundRecorded e ->
                    audit.record("REFUND_RECORDED", e.actorId(), BILLING_ENTRY, e.entryId(), null,
                            Map.of("patientId", e.patientId().toString(), "amountUgx", Long.toString(e.amountUgx()),
                                    "method", e.method().name()));
            case BillingEvent.Reversed e ->
                    audit.record("BILLING_ENTRY_REVERSED", e.actorId(), BILLING_ENTRY, e.entryId(), null,
                            Map.of("patientId", e.patientId().toString(), "reverses", e.originalId().toString(),
                                    "type", e.type().name(), "amountUgx", Long.toString(e.amountUgx())));
            case BillingEvent.InvoiceIssued e ->
                    audit.record("INVOICE_ISSUED", e.actorId(), BILLING_ENTRY, e.invoiceId(), null,
                            Map.of("patientId", e.patientId().toString(), "visitId", e.visitId().toString(),
                                    "totalUgx", Long.toString(e.totalUgx())));
            case BillingEvent.DocumentViewed e ->
                    audit.record("BILLING_DOCUMENT_VIEWED", e.actorId(), BILLING_ENTRY, e.documentId(), null,
                            Map.of("patientId", e.patientId().toString(), "kind", e.kind()));
            case BillingEvent.AccountViewed e ->
                    audit.record("BILLING_ACCOUNT_VIEWED", e.actorId(), PATIENT, e.patientId(), null, null);
            case BillingEvent.CashUpViewed e ->
                    audit.record("CASH_UP_VIEWED", e.actorId(), BILLING_ENTRY, null, null,
                            Map.of("date", e.date(), "payments", Integer.toString(e.paymentCount())));
            case BillingEvent.PriceChanged e ->
                    audit.record("PRICE_CHANGED", e.actorId(), "SERVICE_PRICE", e.priceId(), null,
                            Map.of("kind", e.kind(), "code", e.refCode(), "oldUgx", Long.toString(e.oldUgx()),
                                    "newUgx", Long.toString(e.newUgx())));
            case BillingEvent.DebtorsListed e ->
                    audit.record("DEBTORS_LISTED", e.actorId(), BILLING_ENTRY, null, null,
                            Map.of("results", Integer.toString(e.resultCount())));
        }
    }

    @EventListener
    void on(ClinicalEvent event) {
        switch (event) {
            case ClinicalEvent.VisitOpened e ->
                    audit.record("VISIT_OPENED", e.actorId(), VISIT, e.visitId(), null,
                            Map.of("patientId", e.patientId().toString(), "providerId", e.providerId().toString()));
            case ClinicalEvent.VisitViewed e ->
                    audit.record("VISIT_VIEWED", e.actorId(), VISIT, e.visitId(), null, null);
            case ClinicalEvent.VisitsListed e ->
                    audit.record("VISITS_LISTED", e.actorId(), VISIT, null, null,
                            Map.of("results", Integer.toString(e.resultCount())));
            case ClinicalEvent.ConsultationStarted e ->
                    audit.record("CONSULTATION_STARTED", e.actorId(), "CONSULTATION", e.consultationId(), null,
                            Map.of("visitId", e.visitId().toString()));
            case ClinicalEvent.ConsultationSaved e ->
                    audit.record("CONSULTATION_SAVED", e.actorId(), "CONSULTATION", e.consultationId(), null,
                            Map.of("visitId", e.visitId().toString()));
            case ClinicalEvent.ConsultationCompleted e ->
                    audit.record("CONSULTATION_COMPLETED", e.actorId(), "CONSULTATION", e.consultationId(), null,
                            Map.of("visitId", e.visitId().toString(), "diagnoses", Integer.toString(e.diagnosisCount())));
            case ClinicalEvent.ConsultationViewed e ->
                    audit.record("CONSULTATION_VIEWED", e.actorId(), VISIT, e.visitId(), null, null);
            case ClinicalEvent.AddendumAdded e ->
                    audit.record("ADDENDUM_ADDED", e.actorId(), "CONSULTATION", e.consultationId(), null,
                            Map.of("addendumId", e.addendumId().toString(), "visitId", e.visitId().toString()));
            case ClinicalEvent.TimelineViewed e ->
                    audit.record("PATIENT_TIMELINE_VIEWED", e.actorId(), PATIENT, e.patientId(), null,
                            Map.of("visits", Integer.toString(e.visitCount())));
            case ClinicalEvent.AssessmentRecorded e ->
                    audit.record("ASSESSMENT_RECORDED", e.actorId(), VISIT, e.visitId(), null,
                            Map.of("assessmentId", e.assessmentId().toString(), "priority", e.priority()));
        }
    }

    @EventListener
    void on(LabEvent event) {
        switch (event) {
            case LabEvent.Ordered e ->
                    audit.record("LAB_ORDERED", e.actorId(), LAB_ORDER, e.orderId(), null,
                            Map.of("visitId", e.visitId().toString(), "test", e.testCode(), "priority", e.priority()));
            case LabEvent.Collected e ->
                    audit.record("LAB_SPECIMEN_COLLECTED", e.actorId(), LAB_ORDER, e.orderId(), null, null);
            case LabEvent.Resulted e ->
                    audit.record("LAB_RESULT_ENTERED", e.actorId(), LAB_ORDER, e.orderId(), null, Map.of("flag", e.flag()));
            case LabEvent.Verified e ->
                    audit.record("LAB_RESULT_VERIFIED", e.actorId(), LAB_ORDER, e.orderId(), null, Map.of("flag", e.flag()));
            case LabEvent.Cancelled e ->
                    audit.record("LAB_ORDER_CANCELLED", e.actorId(), LAB_ORDER, e.orderId(), null, null);
            case LabEvent.VisitOrdersViewed e ->
                    audit.record("LAB_ORDERS_VIEWED", e.actorId(), VISIT, e.visitId(), null,
                            Map.of("results", Integer.toString(e.resultCount())));
            case LabEvent.WorklistViewed e ->
                    audit.record("LAB_WORKLIST_VIEWED", e.actorId(), LAB_ORDER, null, null,
                            Map.of("results", Integer.toString(e.resultCount())));
        }
    }

    @EventListener
    void on(PharmacyEvent event) {
        switch (event) {
            case PharmacyEvent.Prescribed e ->
                    audit.record("PRESCRIPTION_WRITTEN", e.actorId(), PRESCRIPTION, e.prescriptionId(), null,
                            Map.of("visitId", e.visitId().toString(), "items", Integer.toString(e.itemCount())));
            case PharmacyEvent.PrescriptionCancelled e ->
                    audit.record("PRESCRIPTION_CANCELLED", e.actorId(), PRESCRIPTION, e.prescriptionId(), null, null);
            case PharmacyEvent.Dispensed e ->
                    audit.record("MEDICINE_DISPENSED", e.actorId(), PRESCRIPTION, e.prescriptionId(), null,
                            Map.of("itemId", e.itemId().toString(), "drug", e.drugCode(), "quantity", Integer.toString(e.quantity())));
            case PharmacyEvent.StockReceived e ->
                    audit.record("STOCK_RECEIVED", e.actorId(), STOCK_BATCH, e.batchId(), null,
                            Map.of("drug", e.drugCode(), "quantity", Integer.toString(e.quantity())));
            case PharmacyEvent.StockAdjusted e ->
                    audit.record("STOCK_ADJUSTED", e.actorId(), STOCK_BATCH, e.batchId(), null,
                            Map.of("drug", e.drugCode(), "delta", Integer.toString(e.delta())));
            case PharmacyEvent.VisitPrescriptionsViewed e ->
                    audit.record("PRESCRIPTIONS_VIEWED", e.actorId(), VISIT, e.visitId(), null,
                            Map.of("results", Integer.toString(e.resultCount())));
            case PharmacyEvent.WorklistViewed e ->
                    audit.record("PHARMACY_WORKLIST_VIEWED", e.actorId(), PRESCRIPTION, null, null,
                            Map.of("results", Integer.toString(e.resultCount())));
        }
    }

    private void user(String action, UUID actorId, UUID userId) {
        audit.record(action, actorId, USER, userId, null, null);
    }
}
