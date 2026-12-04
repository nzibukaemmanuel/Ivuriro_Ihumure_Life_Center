import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Batch, Drug, ItemInput, Prescription } from './pharmacy.models';

const BASE = '/api/v1/pharmacy';

/** Typed wrapper over the pharmacy endpoints. The server decides who may do what. */
@Injectable({ providedIn: 'root' })
export class PharmacyService {
  private readonly http = inject(HttpClient);

  drugs(): Observable<Drug[]> {
    return this.http.get<Drug[]>(`${BASE}/drugs`);
  }

  batches(drugId: string): Observable<Batch[]> {
    return this.http.get<Batch[]>(`${BASE}/drugs/${drugId}/batches`);
  }

  receive(drugId: string, batchNumber: string, expiryDate: string, quantity: number, supplier: string | null): Observable<Batch> {
    return this.http.post<Batch>(`${BASE}/stock/receive`, { drugId, batchNumber, expiryDate, quantity, supplier });
  }

  adjust(batchId: string, delta: number, reason: string): Observable<Batch> {
    return this.http.post<Batch>(`${BASE}/stock/batches/${batchId}/adjust`, { delta, reason });
  }

  /** Prescriptions still to dispense (default) or recently finished ones. */
  prescriptions(finished: boolean): Observable<Prescription[]> {
    return this.http.get<Prescription[]>(`${BASE}/prescriptions`, { params: new HttpParams().set('finished', finished) });
  }

  forVisit(visitId: string): Observable<Prescription[]> {
    return this.http.get<Prescription[]>(`/api/v1/visits/${visitId}/prescriptions`);
  }

  prescribe(visitId: string, notes: string | null, items: ItemInput[]): Observable<Prescription> {
    return this.http.post<Prescription>(`/api/v1/visits/${visitId}/prescriptions`, { notes, items });
  }

  cancel(prescriptionId: string, reason: string): Observable<Prescription> {
    return this.http.post<Prescription>(`${BASE}/prescriptions/${prescriptionId}/cancel`, { reason });
  }

  dispense(itemId: string): Observable<Prescription> {
    return this.http.post<Prescription>(`${BASE}/prescription-items/${itemId}/dispense`, {});
  }
}
