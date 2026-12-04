import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { LabOrder, LabPriority, LabStatus, LabTest } from './lab.models';

/** Typed wrapper over the laboratory endpoints. The server decides who may do what. */
@Injectable({ providedIn: 'root' })
export class LabService {
  private readonly http = inject(HttpClient);

  tests(): Observable<LabTest[]> {
    return this.http.get<LabTest[]>('/api/v1/lab/tests');
  }

  /** Open work by default; pass VERIFIED for finished results. */
  worklist(status: LabStatus | null): Observable<LabOrder[]> {
    return this.http.get<LabOrder[]>('/api/v1/lab/orders', { params: status ? new HttpParams().set('status', status) : undefined });
  }

  forVisit(visitId: string): Observable<LabOrder[]> {
    return this.http.get<LabOrder[]>(`/api/v1/visits/${visitId}/lab-orders`);
  }

  order(visitId: string, testId: string, priority: LabPriority, note: string | null): Observable<LabOrder> {
    return this.http.post<LabOrder>(`/api/v1/visits/${visitId}/lab-orders`, { testId, priority, note });
  }

  collect(o: LabOrder): Observable<LabOrder> {
    return this.http.post<LabOrder>(`/api/v1/lab/orders/${o.id}/collect`, { version: o.version });
  }

  result(o: LabOrder, value: string, abnormal: boolean, comment: string | null): Observable<LabOrder> {
    return this.http.post<LabOrder>(`/api/v1/lab/orders/${o.id}/result`, { version: o.version, value, abnormal, comment });
  }

  verify(o: LabOrder): Observable<LabOrder> {
    return this.http.post<LabOrder>(`/api/v1/lab/orders/${o.id}/verify`, { version: o.version });
  }

  cancel(o: LabOrder, reason: string): Observable<LabOrder> {
    return this.http.post<LabOrder>(`/api/v1/lab/orders/${o.id}/cancel`, { version: o.version, reason });
  }
}
