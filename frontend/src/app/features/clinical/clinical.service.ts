import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AssessmentInput, Consultation, ConsultationDraft, Diagnosis, Timeline, Visit } from './clinical.models';

const VISITS = '/api/v1/visits';

/** Typed wrapper over the visit, nursing assessment and consultation endpoints. The server decides who may do what. */
@Injectable({ providedIn: 'root' })
export class ClinicalService {
  private readonly http = inject(HttpClient);

  day(date: string | null): Observable<Visit[]> {
    return this.http.get<Visit[]>(VISITS, { params: date ? new HttpParams().set('date', date) : undefined });
  }

  timeline(patientId: string): Observable<Timeline> {
    return this.http.get<Timeline>(`/api/v1/patients/${patientId}/timeline`);
  }

  visit(id: string): Observable<Visit> {
    return this.http.get<Visit>(`${VISITS}/${id}`);
  }

  assess(id: string, input: AssessmentInput): Observable<Visit> {
    return this.http.post<Visit>(`${VISITS}/${id}/assessments`, input);
  }

  consultation(visitId: string): Observable<Consultation> {
    return this.http.get<Consultation>(`${VISITS}/${visitId}/consultation`);
  }

  startConsultation(visitId: string): Observable<Consultation> {
    return this.http.post<Consultation>(`${VISITS}/${visitId}/consultation/start`, {});
  }

  saveConsultation(visitId: string, draft: ConsultationDraft): Observable<Consultation> {
    return this.http.put<Consultation>(`${VISITS}/${visitId}/consultation`, draft);
  }

  /** feeUgx is what the doctor charges this patient; leave it out to use the price list, 0 for no charge. */
  completeConsultation(visitId: string, version: number, feeUgx?: number): Observable<Consultation> {
    return this.http.post<Consultation>(`${VISITS}/${visitId}/consultation/complete`,
      feeUgx === undefined ? { version } : { version, feeUgx });
  }

  addAddendum(visitId: string, text: string): Observable<Consultation> {
    return this.http.post<Consultation>(`${VISITS}/${visitId}/consultation/addenda`, { text });
  }

  searchCodes(search: string): Observable<Diagnosis[]> {
    return this.http.get<Diagnosis[]>('/api/v1/diagnosis-codes', { params: new HttpParams().set('search', search) });
  }
}
