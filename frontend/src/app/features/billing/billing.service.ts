import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Account, CashUp, CreditNote, Statement, Debtors, Entry, Invoice, PaymentMethod, Price, PriceChange, Receipt, VisitOption } from './billing.models';

const BILLING = '/api/v1/billing';

/** Typed wrapper over the billing endpoints. The server decides who may read or change accounts. */
@Injectable({ providedIn: 'root' })
export class BillingService {
  private readonly http = inject(HttpClient);

  debtors(page: number, size: number): Observable<Debtors> {
    return this.http.get<Debtors>(`${BILLING}/debtors`, { params: new HttpParams().set('page', page).set('size', size) });
  }

  account(patientId: string): Observable<Account> {
    return this.http.get<Account>(`${BILLING}/patients/${patientId}`);
  }

  addCharge(patientId: string, description: string, amountUgx: number, visitId: string | null = null): Observable<Entry> {
    const body = visitId ? { description, amountUgx, visitId } : { description, amountUgx };
    return this.http.post<Entry>(`${BILLING}/patients/${patientId}/charges`, body);
  }

  visits(patientId: string): Observable<VisitOption[]> {
    return this.http.get<VisitOption[]>(`${BILLING}/patients/${patientId}/visits`);
  }

  receipt(entryId: string): Observable<Receipt> {
    return this.http.get<Receipt>(`${BILLING}/entries/${entryId}/receipt`);
  }

  cashUp(date: string): Observable<CashUp> {
    return this.http.get<CashUp>(`${BILLING}/cash-up`, { params: new HttpParams().set('date', date) });
  }

  statement(patientId: string): Observable<Statement> {
    return this.http.get<Statement>(`${BILLING}/patients/${patientId}/statement`);
  }

  creditNote(entryId: string): Observable<CreditNote> {
    return this.http.get<CreditNote>(`${BILLING}/entries/${entryId}/credit-note`);
  }

  prices(): Observable<Price[]> {
    return this.http.get<Price[]>(`${BILLING}/prices`);
  }

  setPrice(id: string, priceUgx: number): Observable<Price> {
    return this.http.put<Price>(`${BILLING}/prices/${id}`, { priceUgx });
  }

  invoice(visitId: string): Observable<Invoice> {
    return this.http.get<Invoice>(`${BILLING}/visits/${visitId}/invoice`);
  }

  issueInvoice(visitId: string): Observable<Invoice> {
    return this.http.post<Invoice>(`${BILLING}/visits/${visitId}/invoice`, {});
  }

  priceHistory(priceId: string): Observable<PriceChange[]> {
    return this.http.get<PriceChange[]>(`${BILLING}/prices/${priceId}/history`);
  }

  refund(patientId: string, amountUgx: number, method: PaymentMethod, reference: string | null, reason: string): Observable<Entry> {
    return this.http.post<Entry>(`${BILLING}/patients/${patientId}/refunds`, { amountUgx, method, reference, reason });
  }

  recordPayment(patientId: string, amountUgx: number, method: PaymentMethod, reference: string | null): Observable<Entry> {
    return this.http.post<Entry>(`${BILLING}/patients/${patientId}/payments`, { amountUgx, method, reference });
  }

  reverse(entryId: string, reason: string): Observable<Entry> {
    return this.http.post<Entry>(`${BILLING}/entries/${entryId}/reverse`, { reason });
  }
}
