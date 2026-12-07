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

/** `PATIENT_REGISTERED` becomes `Patient registered`. */
export function actionLabel(code: string): string {
  const text = code.toLowerCase().replace(/_/g, ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** The recorded details as short "key: value" pairs; nothing sensitive is stored there, only ids and metadata. */
export function detailPairs(details: Record<string, unknown> | null): string[] {
  if (!details) return [];
  return Object.entries(details).map(([k, v]) => `${k}: ${typeof v === 'object' ? JSON.stringify(v) : String(v)}`);
}
