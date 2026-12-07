import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { addDays, clinicInstant } from '../../core/clinic-time';
import { Page } from '../patients/patient.models';
import { AuditEntry, AuditFilterOptions, AuditQuery } from './audit.models';

const AUDIT = '/api/v1/audit-logs';

/** Read-only: the audit log can be searched and exported but never changed. */
@Injectable({ providedIn: 'root' })
export class AuditService {
  private readonly http = inject(HttpClient);

  list(q: AuditQuery): Observable<Page<AuditEntry>> {
    let params = new HttpParams().set('page', q.page).set('size', q.size).set('sort', 'occurredAt,desc');
    if (q.actorId) params = params.set('actorId', q.actorId);
    if (q.action) params = params.set('action', q.action);
    if (q.entityType) params = params.set('entityType', q.entityType);
    // Whole clinic days: start of the first day up to, but not including, the day after the last.
    if (q.from) params = params.set('from', clinicInstant(q.from, '00:00'));
    if (q.to) params = params.set('to', clinicInstant(addDays(q.to, 1), '00:00'));
    return this.http.get<Page<AuditEntry>>(AUDIT, { params });
  }

  options(): Observable<AuditFilterOptions> {
    return this.http.get<AuditFilterOptions>(`${AUDIT}/filters`);
  }
}

/** What the person did, in plain words, for every kind of entry the system records. */
const ACTIVITY: Record<string, string> = {
  LOGIN_SUCCEEDED: 'Signed in',
  LOGIN_FAILED: 'Failed to sign in',
  LOGOUT: 'Signed out',
  PASSWORD_CHANGED: 'Changed their password',
  ACCOUNT_LOCKED: 'Account locked after too many wrong passwords',
  REFRESH_REUSE_DETECTED: 'Sign-in reuse detected and the session ended',
  USER_CREATED: 'Added a staff account',
  USER_UPDATED: "Changed a staff member's details",
  USER_ACTIVATED: 'Re-activated a staff account',
  USER_DEACTIVATED: 'Deactivated a staff account',
  USER_PASSWORD_RESET: "Reset a staff member's password",
  PATIENT_REGISTERED: 'Registered a new patient',
  PATIENT_DUPLICATE_WARNING_OVERRIDDEN: 'Registered a patient despite a possible-duplicate warning',
  PATIENT_UPDATED: "Updated a patient's details",
  PATIENT_ARCHIVED: 'Archived a patient',
  PATIENT_RESTORED: 'Restored an archived patient',
  PATIENT_SEARCHED: 'Searched for a patient',
  PATIENT_VIEWED: "Opened a patient's record",
  PATIENT_TIMELINE_VIEWED: "Opened a patient's visit history",
  CONSENT_RECORDED: "Recorded a patient's consent",
  ALLERGY_ADDED: 'Added an allergy to a patient',
  ALLERGY_UPDATED: "Updated a patient's allergy",
  ALERT_ADDED: 'Added a medical alert to a patient',
  ALERT_UPDATED: "Updated a patient's medical alert",
  APPOINTMENT_BOOKED: 'Booked an appointment',
  APPOINTMENT_RESCHEDULED: 'Moved an appointment to another time',
  APPOINTMENT_CANCELLED: 'Cancelled an appointment',
  APPOINTMENT_CHECKED_IN: 'Checked a patient in for an appointment',
  APPOINTMENT_NO_SHOW: 'Marked a patient as not turned up',
  APPOINTMENT_VIEWED: 'Opened an appointment',
  APPOINTMENTS_LISTED: 'Looked at the appointments list',
  WALK_IN_ADDED: 'Added a walk-in patient',
  TIME_OFF_ADDED: 'Added time off for a doctor',
  TIME_OFF_REMOVED: 'Removed time off for a doctor',
  WORKING_HOURS_REPLACED: "Changed a doctor's working hours",
  VISIT_OPENED: 'Opened a visit for a patient',
  VISIT_VIEWED: 'Opened a visit',
  VISITS_LISTED: 'Looked at the visits queue',
  ASSESSMENT_RECORDED: "Recorded a patient's vitals",
  CONSULTATION_STARTED: 'Started a consultation',
  CONSULTATION_SAVED: 'Saved a consultation note draft',
  CONSULTATION_COMPLETED: 'Completed a consultation note',
  CONSULTATION_VIEWED: 'Opened a consultation note',
  ADDENDUM_ADDED: 'Added an addendum to a consultation note',
  LAB_ORDERED: 'Ordered a lab test',
  LAB_ORDERS_VIEWED: "Looked at a patient's lab orders",
  LAB_ORDER_CANCELLED: 'Cancelled a lab test',
  LAB_SPECIMEN_COLLECTED: 'Marked a specimen as collected',
  LAB_RESULT_ENTERED: 'Entered a lab result',
  LAB_RESULT_VERIFIED: 'Verified a lab result',
  LAB_WORKLIST_VIEWED: 'Opened the laboratory worklist',
  PRESCRIPTION_WRITTEN: 'Wrote a prescription',
  PRESCRIPTION_CANCELLED: 'Cancelled a prescription',
  PRESCRIPTIONS_VIEWED: "Looked at a patient's prescriptions",
  MEDICINE_DISPENSED: 'Dispensed a medicine',
  PHARMACY_WORKLIST_VIEWED: 'Opened the pharmacy worklist',
  STOCK_RECEIVED: 'Received stock into the pharmacy',
  STOCK_ADJUSTED: 'Adjusted pharmacy stock',
  CHARGE_ADDED: "Added a charge to a patient's account",
  PAYMENT_RECORDED: 'Recorded a payment',
  REFUND_RECORDED: 'Recorded a refund',
  BILLING_ENTRY_REVERSED: 'Reversed a charge or a payment',
  INVOICE_ISSUED: 'Issued a visit invoice',
  BILLING_ACCOUNT_VIEWED: "Opened a patient's billing account",
  BILLING_DOCUMENT_VIEWED: 'Opened an invoice, receipt or credit note',
  CASH_UP_VIEWED: 'Opened the end-of-day cash-up',
  DEBTORS_LISTED: 'Looked at the patients who owe',
  PRICE_CHANGED: 'Changed a price on the price list',
  REPORT_VIEWED: 'Opened the Reports page',
  DATA_EXPORTED: 'Downloaded a list or a report',
  AUDIT_LOG_VIEWED: 'Opened the Audit log',
  MESSAGE_SENT: 'Sent a message',
};

/** What happened in plain words: "Registered a new patient", never `PATIENT_REGISTERED`. Unknown codes are spelled out. */
export function actionLabel(code: string): string {
  const known = ACTIVITY[code];
  if (known) return known;
  const text = code.toLowerCase().replace(/_/g, ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

const ID_LIKE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** `patientNumber` becomes `Patient number`. */
function words(key: string): string {
  const spaced = key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/_/g, ' ').toLowerCase();
  return spaced.charAt(0).toUpperCase() + spaced.slice(1);
}

/** The recorded details as short "Label: value" pairs. Internal ids mean nothing to a reader, so they are left out. */
export function detailPairs(details: Record<string, unknown> | null): string[] {
  if (!details) return [];
  return Object.entries(details)
    .filter(([, v]) => !(typeof v === 'string' && ID_LIKE.test(v)))
    .map(([k, v]) => `${words(k)}: ${typeof v === 'object' ? JSON.stringify(v) : String(v)}`);
}
