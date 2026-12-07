import { HttpClient, HttpContext, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { QUIET } from '../../core/loading/loading.service';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  Alert,
  AlertCategory,
  Allergy,
  AllergyStatus,
  ConsentGivenBy,
  ConsentSummary,
  ConsentType,
  Page,
  Patient,
  PatientInput,
  PatientQuery,
  PatientSummary,
  Severity,
} from './patient.models';

const BASE = '/api/v1/patients';

/** Thin typed wrapper over the patient endpoints. No caching: clinical data must always be fresh. */
@Injectable({ providedIn: 'root' })
export class PatientService {
  private readonly http = inject(HttpClient);

  /** `quiet` is for search-as-you-type boxes, which show their own progress instead of the page's top bar. */
  search(q: PatientQuery, quiet = false): Observable<Page<PatientSummary>> {
    let params = new HttpParams().set('status', q.status).set('page', q.page).set('size', q.size);
    if (q.search.trim()) {
      params = params.set('search', q.search.trim());
    }
    if (q.registeredFrom) {
      params = params.set('registeredFrom', q.registeredFrom);
    }
    if (q.registeredTo) {
      params = params.set('registeredTo', q.registeredTo);
    }
    return this.http.get<Page<PatientSummary>>(BASE, { params, context: quiet ? new HttpContext().set(QUIET, true) : undefined });
  }

  get(id: string): Observable<Patient> {
    return this.http.get<Patient>(`${BASE}/${id}`);
  }

  /** @param confirmNotDuplicate send true only after the user has reviewed the possible matches */
  register(input: PatientInput, confirmNotDuplicate: boolean): Observable<Patient> {
    return this.http.post<Patient>(BASE, { ...input, confirmNotDuplicate });
  }

  update(id: string, version: number, input: PatientInput): Observable<Patient> {
    return this.http.put<Patient>(`${BASE}/${id}`, { ...input, version });
  }

  archive(id: string, reason: string): Observable<Patient> {
    return this.http.post<Patient>(`${BASE}/${id}/archive`, { reason });
  }

  restore(id: string): Observable<Patient> {
    return this.http.post<Patient>(`${BASE}/${id}/restore`, null);
  }

  allergies(id: string): Observable<Allergy[]> {
    return this.http.get<Allergy[]>(`${BASE}/${id}/allergies`);
  }

  addAllergy(id: string, a: { substance: string; reaction: string | null; severity: Severity }): Observable<Allergy> {
    return this.http.post<Allergy>(`${BASE}/${id}/allergies`, a);
  }

  updateAllergy(id: string, a: Allergy, status: AllergyStatus): Observable<Allergy> {
    return this.http.put<Allergy>(`${BASE}/${id}/allergies/${a.id}`, {
      version: a.version,
      reaction: a.reaction,
      severity: a.severity,
      status,
    });
  }

  alerts(id: string): Observable<Alert[]> {
    return this.http.get<Alert[]>(`${BASE}/${id}/alerts`);
  }

  addAlert(id: string, a: { category: AlertCategory; message: string }): Observable<Alert> {
    return this.http.post<Alert>(`${BASE}/${id}/alerts`, a);
  }

  setAlertActive(id: string, a: Alert, active: boolean): Observable<Alert> {
    return this.http.put<Alert>(`${BASE}/${id}/alerts/${a.id}`, { version: a.version, message: a.message, active });
  }

  consents(id: string): Observable<ConsentSummary> {
    return this.http.get<ConsentSummary>(`${BASE}/${id}/consents`);
  }

  recordConsent(
    id: string,
    c: { consentType: ConsentType; granted: boolean; givenBy: ConsentGivenBy; note: string | null },
  ): Observable<ConsentSummary> {
    return this.http.post<ConsentSummary>(`${BASE}/${id}/consents`, c);
  }
}

/** One readable sentence for an API error, never a stack trace or raw JSON. */
export function describeError(e: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (e instanceof HttpErrorResponse) {
    if (e.status === 0) return 'Cannot reach the server. Check your connection.';
    if (e.status === 403) return 'You do not have permission to do this.';
    const body = e.error as { message?: string; violations?: { field: string; message: string }[] } | null;
    if (body?.violations?.length) return body.violations.map((v) => v.message).join(' ');
    // A bare "Not Found" means the server does not know this address at all, usually because it is mid-update.
    if (e.status === 404 && (!body?.message || body.message === 'Not Found')) {
      return 'This page could not load because the server does not have it yet. Refresh the page; if it keeps happening, tell your administrator.';
    }
    if (e.status >= 400 && e.status < 500 && typeof body?.message === 'string') return body.message;
  }
  return fallback;
}
