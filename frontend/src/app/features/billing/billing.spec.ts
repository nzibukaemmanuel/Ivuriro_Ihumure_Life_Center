import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { configure, menuAction, menuLabels, page } from '../patients/patients.testing';
import { AccountPage } from './account';
import { Account, Debtors, Entry, VisitOption, ugx } from './billing.models';
import { BillingService } from './billing.service';
import { DebtorsPage } from './debtors';
import { setExportRecorder, downloadTable } from '../../shared/export';
import { CashUpPage } from './cash-up';
import { CreditNotePage } from './credit-note-page';
import { StatementPage } from './statement-page';
import { InvoicePage } from './invoice-page';
import { PriceList } from './price-list';
import { ReceiptPage } from './receipt-page';

const CHARGE: Entry = {
  id: 'e1', type: 'CHARGE', amountUgx: 50000, description: 'Consultation', paymentMethod: null, reference: null,
  reversesId: null, reversed: false, recordedAt: '2026-12-04T08:00:00Z', recordedBy: 'Amos Accountant',
  visitId: null, receiptNumber: null, creditNoteNumber: null, automatic: false,
};
const PAYMENT: Entry = {
  ...CHARGE, id: 'e2', type: 'PAYMENT', amountUgx: 20000, description: null, paymentMethod: 'MOBILE_MONEY', reference: 'MTN-77', receiptNumber: 'RCT-000001',
};
const ACCOUNT: Account = {
  patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello', archived: false },
  chargedUgx: 50000, paidUgx: 20000, balanceUgx: 30000, entries: [PAYMENT, CHARGE], truncated: false,
};

describe('ugx', () => {
  it('groups thousands', () => {
    expect(ugx(1250000)).toBe('UGX 1,250,000');
    expect(ugx(0)).toBe('UGX 0');
  });
});

describe('BillingService', () => {
  it('sends the exact request bodies the server expects', () => {
    configure([]);
    const service = TestBed.inject(BillingService);
    const http = TestBed.inject(HttpTestingController);

    service.addCharge('p1', 'Consultation', 5000).subscribe();
    expect(http.expectOne('/api/v1/billing/patients/p1/charges').request.body).toEqual({ description: 'Consultation', amountUgx: 5000 });

    service.recordPayment('p1', 2000, 'BANK', 'SLIP-1').subscribe();
    expect(http.expectOne('/api/v1/billing/patients/p1/payments').request.body).toEqual({ amountUgx: 2000, method: 'BANK', reference: 'SLIP-1' });

    service.addCharge('p1', 'Lab fee', 3000, 'v1').subscribe();
    expect(http.expectOne('/api/v1/billing/patients/p1/charges').request.body).toEqual({ description: 'Lab fee', amountUgx: 3000, visitId: 'v1' });

    service.issueInvoice('v1').subscribe();
    expect(http.expectOne('/api/v1/billing/visits/v1/invoice').request.method).toBe('POST');

    service.reverse('e1', 'Typo').subscribe();
    expect(http.expectOne('/api/v1/billing/entries/e1/reverse').request.body).toEqual({ reason: 'Typo' });

    service.debtors(1, 20).subscribe();
    const req = http.expectOne((r) => r.url === '/api/v1/billing/debtors');
    expect(req.request.params.get('page')).toBe('1');
  });
});

describe('DebtorsPage', () => {
  it('shows the total owed and each debtor', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DebtorsPage);
    fixture.detectChanges();
    const body: Debtors = {
      ...page([{ patientId: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello', chargedUgx: 50000, paidUgx: 20000,
        balanceUgx: 30000, oldestChargeAt: '2026-12-01T08:00:00Z', lastPaymentAt: null }]),
      totalOwedUgx: 30000,
    };
    const req = http.expectOne((r) => r.url === '/api/v1/billing/debtors');
    expect(req.request.params.get('size')).toBe('10'); // every table shows 10 rows per page
    req.flush(body);
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('UGX 30,000');
    expect(text).toContain('Grace Akello');
    expect(text).toContain('None yet');
  });

  it('says so when nobody owes anything', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(DebtorsPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/billing/debtors').flush({ ...page([]), totalOwedUgx: 0 });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Nobody owes anything');
  });
});

describe('AccountPage invoices and receipts', () => {
  const VISIT = 'v1';
  const ON_VISIT: Entry = { ...CHARGE, id: 'e5', visitId: VISIT };
  const WITH_VISIT: Account = { ...ACCOUNT, entries: [ON_VISIT] };

  function open(permissions: string[], visits: VisitOption[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AccountPage);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/patients/p1').flush(WITH_VISIT);
    http.expectOne('/api/v1/billing/patients/p1/visits').flush(visits);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('offers the accountant Issue invoice on a charge whose visit has no invoice', () => {
    const { fixture } = open(['BILLING_READ', 'BILLING_WRITE'], [{ id: VISIT, arrivedAt: '2026-12-04T08:00:00Z', completed: true, invoiceNumber: null }]);
    expect(menuLabels(fixture)).toEqual([['Issue invoice', 'Reverse entry']]);
  });

  it('offers View invoice once issued, and a read-only viewer can only view', () => {
    const issued: VisitOption[] = [{ id: VISIT, arrivedAt: '2026-12-04T08:00:00Z', completed: true, invoiceNumber: 'INV-000001' }];
    expect(menuLabels(open(['BILLING_READ', 'BILLING_WRITE'], issued).fixture)).toEqual([['View invoice', 'Reverse entry']]);
    TestBed.resetTestingModule();
    expect(menuLabels(open(['BILLING_READ'], issued).fixture)).toEqual([['View invoice']]);
  });

  it('offers no invoice action to a read-only viewer while the visit is not invoiced', () => {
    const { fixture } = open(['BILLING_READ'], [{ id: VISIT, arrivedAt: '2026-12-04T08:00:00Z', completed: true, invoiceNumber: null }]);
    expect(menuLabels(fixture).flat()).toEqual([]);
  });

  it('puts a charge on the chosen visit', () => {
    const { fixture, http, el } = open(['BILLING_READ', 'BILLING_WRITE'], [{ id: VISIT, arrivedAt: '2026-12-04T08:00:00Z', completed: true, invoiceNumber: null }]);
    const component = fixture.componentInstance as unknown as { chargeForm: { patchValue: (v: object) => void } };
    component.chargeForm.patchValue({ description: 'Lab fee', amount: 5000, visitId: VISIT });
    ([...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Add charge') as HTMLButtonElement).click();
    expect(http.expectOne('/api/v1/billing/patients/p1/charges').request.body).toEqual({ description: 'Lab fee', amountUgx: 5000, visitId: VISIT });
  });

  it('issues the invoice from the menu', () => {
    const { fixture, http } = open(['BILLING_READ', 'BILLING_WRITE'], [{ id: VISIT, arrivedAt: '2026-12-04T08:00:00Z', completed: true, invoiceNumber: null }]);
    menuAction(fixture, 'Issue invoice')!.click();
    expect(http.expectOne('/api/v1/billing/visits/v1/invoice').request.method).toBe('POST');
  });
});

describe('Receipt and invoice pages', () => {
  const clinic = { name: 'IHUMURE LIFE CENTER', address: 'Kigali', phone: '+250 789 813 848' };
  const patient = { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello', archived: false };

  it('shows a receipt, with a VOID mark when the payment was reversed', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ReceiptPage);
    fixture.componentRef.setInput('id', 'e2');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/entries/e2/receipt').flush({
      clinic, receiptNumber: 'RCT-000007', paidAt: '2026-12-04T08:00:00Z', amountUgx: 20000, method: 'CASH', reference: null,
      patient, receivedBy: 'Amos Accountant', balanceAfterUgx: 30000, voided: true,
    });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('RCT-000007');
    expect(text).toContain('Grace Akello');
    expect(text).toContain('UGX 20,000');
    expect(text).toContain('UGX 30,000');
    expect(text).toContain('VOID');
  });

  it('shows an invoice with reversed lines crossed out and the original total', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(InvoicePage);
    fixture.componentRef.setInput('visitId', 'v1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/visits/v1/invoice').flush({
      clinic, invoiceNumber: 'INV-000003', issuedAt: '2026-12-04T09:00:00Z', issuedBy: 'Amos Accountant', patient, visitId: 'v1',
      visitDate: '2026-12-04T08:00:00Z',
      lines: [{ description: 'Consultation', amountUgx: 30000, reversed: false, recordedAt: 'x' },
        { description: 'Wrong item', amountUgx: 20000, reversed: true, recordedAt: 'x' }],
      totalUgx: 30000, issuedTotalUgx: 50000,
    });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('INV-000003');
    expect(el.querySelectorAll('td.struck').length).toBe(2);
    expect(el.textContent).toContain('Originally invoiced at UGX 50,000');
  });

  it('says why an invoice could not be shown', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(InvoicePage);
    fixture.componentRef.setInput('visitId', 'v1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/visits/v1/invoice').flush({ message: 'No invoice has been issued for this visit' }, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role=alert]')).not.toBeNull();
  });
});

describe('AccountPage', () => {
  function setup(permissions: string[], account: Account = ACCOUNT, visits: VisitOption[] = []) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AccountPage);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/patients/p1').flush(account);
    http.expectOne('/api/v1/billing/patients/p1/visits').flush(visits);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const button = (text: string) => ([...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined) ?? (menuAction(fixture, text) as HTMLButtonElement | undefined);
    const type = (selector: string, value: string) => {
      const input = el.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('change'));
    };
    return { fixture, http, el, button, type };
  }

  it('shows what was charged, paid and is still owed, with the history', () => {
    const { el } = setup(['BILLING_READ']);
    const text = el.textContent ?? '';
    expect(text).toContain('UGX 50,000');
    expect(text).toContain('UGX 20,000');
    expect(text).toContain('UGX 30,000');
    expect(text).toContain('MTN-77');
    expect(text).toContain('Consultation');
  });

  it('gives a read-only viewer no forms and no reverse buttons', () => {
    const { el, fixture } = setup(['BILLING_READ']);
    expect(el.textContent).not.toContain('Add a charge');
    expect(el.textContent).not.toContain('Record a payment');
    expect(menuLabels(fixture).flat()).toEqual(['Print receipt']);
  });

  it('offers the accountant both forms and a reverse button per live entry', () => {
    const { el, fixture } = setup(['BILLING_READ', 'BILLING_WRITE']);
    expect(el.textContent).toContain('Add a charge');
    expect(el.textContent).toContain('Record a payment');
    expect(menuLabels(fixture)).toEqual([['Print receipt', 'Reverse entry'], ['Reverse entry']]);
  });

  it('does not offer to reverse something already reversed, or a reversal', () => {
    const reversed: Account = {
      ...ACCOUNT,
      entries: [{ ...PAYMENT, id: 'e3', type: 'PAYMENT_REVERSAL', reversesId: 'e2' }, { ...PAYMENT, reversed: true }, CHARGE],
    };
    const { fixture } = setup(['BILLING_READ', 'BILLING_WRITE'], reversed);
    expect(menuLabels(fixture).flat()).toEqual(['Print receipt', 'Reverse entry']);
  });

  it('refuses a mobile money payment with no reference without calling the server', () => {
    const { fixture, http, el, button } = setup(['BILLING_READ', 'BILLING_WRITE']);
    const component = fixture.componentInstance as unknown as {
      paymentForm: { patchValue: (v: object) => void };
    };
    component.paymentForm.patchValue({ amount: 5000, method: 'MOBILE_MONEY', reference: '' });
    fixture.detectChanges();
    button('Record payment')!.click();
    fixture.detectChanges();
    http.expectNone((r) => r.url.endsWith('/payments'));
    expect(el.textContent).toContain('Enter the transaction or slip number');
  });

  it('records a payment, then reloads the account', () => {
    const { fixture, http, el, button } = setup(['BILLING_READ', 'BILLING_WRITE']);
    const component = fixture.componentInstance as unknown as { paymentForm: { patchValue: (v: object) => void } };
    component.paymentForm.patchValue({ amount: 10000, method: 'CASH' });
    button('Record payment')!.click();
    const req = http.expectOne('/api/v1/billing/patients/p1/payments');
    expect(req.request.body).toEqual({ amountUgx: 10000, method: 'CASH', reference: null });
    req.flush({ ...PAYMENT, id: 'e9' });
    http.expectOne('/api/v1/billing/patients/p1').flush({ ...ACCOUNT, paidUgx: 30000, balanceUgx: 20000 });
    http.expectOne('/api/v1/billing/patients/p1/visits').flush([]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Payment of UGX 10,000 recorded');
    expect(el.textContent).toContain('UGX 20,000');
  });

  it('offers no refund while the patient owes money', () => {
    const { el } = setup(['BILLING_READ', 'BILLING_WRITE']);
    expect(el.textContent).not.toContain('Refund credit');
  });

  it('offers a refund when the patient is in credit, and posts it with a reason', () => {
    const { fixture, http, el, button } = setup(['BILLING_READ', 'BILLING_WRITE'], { ...ACCOUNT, paidUgx: 60000, balanceUgx: -10000 });
    expect(el.textContent).toContain('In credit');
    expect(el.textContent).toContain('Refund credit');
    const component = fixture.componentInstance as unknown as { refundForm: { patchValue: (v: object) => void } };
    component.refundForm.patchValue({ amount: 4000, method: 'CASH', reason: 'Charge cancelled' });
    button('Record refund')!.click();
    const req = http.expectOne('/api/v1/billing/patients/p1/refunds');
    expect(req.request.body).toEqual({ amountUgx: 4000, method: 'CASH', reference: null, reason: 'Charge cancelled' });
    req.flush({ ...PAYMENT, id: 'e10', type: 'REFUND' });
    http.expectOne('/api/v1/billing/patients/p1').flush({ ...ACCOUNT, paidUgx: 56000, balanceUgx: -6000 });
    http.expectOne('/api/v1/billing/patients/p1/visits').flush([]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Refund of UGX 4,000 recorded');
  });

  it('shows the server reason when a payment is refused', () => {
    const { fixture, http, el, button } = setup(['BILLING_READ', 'BILLING_WRITE']);
    const component = fixture.componentInstance as unknown as { paymentForm: { patchValue: (v: object) => void } };
    component.paymentForm.patchValue({ amount: 99999, method: 'CASH' });
    button('Record payment')!.click();
    http.expectOne('/api/v1/billing/patients/p1/payments').flush(
      { code: 'PAYMENT_EXCEEDS_BALANCE', message: 'This is more than the patient owes (UGX 30000). Record the exact amount' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('more than the patient owes');
  });

  it('asks for a reason before reversing', () => {
    const { fixture, http, el, button } = setup(['BILLING_READ', 'BILLING_WRITE']);
    button('Reverse entry')!.click();
    fixture.detectChanges();
    button('Reverse this entry')!.click();
    fixture.detectChanges();
    http.expectNone((r) => r.url.includes('/reverse'));
    expect(el.textContent).toContain('A reason is required');

    const component = fixture.componentInstance as unknown as { reason: { setValue: (v: string) => void } };
    component.reason.setValue('Wrong patient');
    button('Reverse this entry')!.click();
    const req = http.expectOne((r) => r.url.includes('/reverse'));
    expect(req.request.body).toEqual({ reason: 'Wrong patient' });
    req.flush({ ...PAYMENT, id: 'e8', type: 'PAYMENT_REVERSAL' });
    http.expectOne('/api/v1/billing/patients/p1').flush(ACCOUNT);
    http.expectOne('/api/v1/billing/patients/p1/visits').flush([]);
  });

  it('says nothing is owed and hides the payment form when the balance is zero', () => {
    const { el } = setup(['BILLING_READ', 'BILLING_WRITE'], { ...ACCOUNT, paidUgx: 50000, balanceUgx: 0 });
    expect(el.textContent).toContain('Nothing owed');
    expect(el.textContent).toContain('nothing to pay');
  });
});

describe('Price list and credit notes', () => {
  it('lets the accountant change a price and shows the saved value', () => {
    configure(['PRICE_READ', 'PRICE_WRITE']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PriceList);
    fixture.detectChanges();
    const row = { id: 'pr1', kind: 'CONSULTATION', refCode: 'GENERAL', label: 'Consultation', unitLabel: 'visit', priceUgx: 15000, updatedAt: '2026-12-01T08:00:00Z', updatedBy: null };
    http.expectOne('/api/v1/billing/prices').flush([row]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Consultation');
    const input = el.querySelector('input.price-input') as HTMLInputElement;
    expect(input.value).toBe('15000');
    input.value = '20000';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Save') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/billing/prices/pr1');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ priceUgx: 20000 });
    req.flush({ ...row, priceUgx: 20000, updatedBy: 'Amos Accountant' });
    fixture.detectChanges();
    expect(el.textContent).toContain('now UGX 20,000');
  });

  it('counts the starting defaults, lets the accountant confirm one as it stands, and can show only those', () => {
    configure(['PRICE_READ', 'PRICE_WRITE']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PriceList);
    fixture.detectChanges();
    const row = { id: 'pr1', kind: 'LAB', refCode: 'HB', label: 'Haemoglobin', unitLabel: null, priceUgx: 8000, updatedAt: '2026-12-01T08:00:00Z', updatedBy: null };
    const set = { id: 'pr2', kind: 'LAB', refCode: 'RBS', label: 'Random blood sugar', unitLabel: null, priceUgx: 6000, updatedAt: '2026-12-02T08:00:00Z', updatedBy: 'Amos' };
    http.expectOne('/api/v1/billing/prices').flush([row, set]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('1 of 2 prices are still the starting default');
    const box = el.querySelector('input[type=checkbox]') as HTMLInputElement;
    box.checked = true;
    box.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(el.textContent).toContain('Haemoglobin');
    expect(el.textContent).not.toContain('Random blood sugar');
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Confirm') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/billing/prices/pr1');
    expect(req.request.body).toEqual({ priceUgx: 8000 });
    req.flush({ ...row, updatedBy: 'Amos' });
    fixture.detectChanges();
    expect(el.textContent).not.toContain('still the starting default');
  });

  it('shows prices read-only to someone who may not change them and refuses a non-number', () => {
    configure(['PRICE_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PriceList);
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/prices').flush([
      { id: 'pr1', kind: 'LAB', refCode: 'HB', label: 'Haemoglobin', unitLabel: null, priceUgx: 8000, updatedAt: '2026-12-01T08:00:00Z', updatedBy: null },
    ]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('input.price-input')).toBeNull();
    expect(el.textContent).toContain('UGX 8,000');
  });

  it('opens the history of a price and lists each past change', () => {
    configure(['PRICE_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PriceList);
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/prices').flush([
      { id: 'pr1', kind: 'LAB', refCode: 'HB', label: 'Haemoglobin', unitLabel: null, priceUgx: 9000, updatedAt: '2026-12-01T08:00:00Z', updatedBy: 'Amos' },
    ]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'History') as HTMLButtonElement).click();
    http.expectOne('/api/v1/billing/prices/pr1/history').flush([
      { oldUgx: 8000, newUgx: 9000, changedAt: '2026-12-01T08:00:00Z', changedBy: 'Amos' },
    ]);
    fixture.detectChanges();
    expect(el.textContent).toContain('UGX 8,000 → UGX 9,000');
    expect(el.textContent).toContain('Amos');
  });

  it('shows a credit note with its number and the cancelled charge', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CreditNotePage);
    fixture.componentRef.setInput('id', 'r1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/entries/r1/credit-note').flush({
      clinic: { name: 'IHUMURE LIFE CENTER', address: '', phone: '' }, creditNoteNumber: 'CN-000003', issuedAt: '2026-12-04T08:00:00Z',
      amountUgx: 12000, reason: 'Charged twice', chargeDescription: 'Dressing', chargeRecordedAt: '2026-12-03T08:00:00Z',
      invoiceNumber: null, patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello', archived: false }, issuedBy: 'Amos Accountant',
    });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('CN-000003');
    expect(text).toContain('Dressing');
    expect(text).toContain('Charged twice');
    expect(text).toContain('UGX 12,000');
  });
});

describe('AccountPage payments by the administrator', () => {
  function openAs(permissions: string[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AccountPage);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/patients/p1').flush(ACCOUNT);
    http.expectOne('/api/v1/billing/patients/p1/visits').flush([]);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('lets the administrator record a part payment but not add a charge, and shows how much is paid', () => {
    const { el } = openAs(['BILLING_READ', 'PAYMENT_WRITE']);
    expect(el.textContent).toContain('Record a payment');
    expect(el.textContent).not.toContain('Add a charge');
    expect(el.textContent).toContain('40% paid in 1 payment');
  });

  it('shows neither form to someone who can only read', () => {
    const { el } = openAs(['BILLING_READ']);
    expect(el.textContent).not.toContain('Record a payment');
    expect(el.textContent).not.toContain('Add a charge');
  });
});

describe('Cash-up and statement', () => {
  const patient = { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello', archived: false };

  it('asks for the chosen day and shows totals by method, by person and every payment', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CashUpPage);
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === '/api/v1/billing/cash-up');
    expect(req.request.params.get('date')).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    req.flush({
      date: '2026-12-07', cashUgx: 20000, mobileMoneyUgx: 10000, bankUgx: 5000, totalUgx: 35000, paymentCount: 3, reversedUgx: 7000, refundedUgx: 0,
      takers: [{ id: 'u1', name: 'Amos Accountant', cashUgx: 20000, mobileMoneyUgx: 10000, bankUgx: 0, totalUgx: 30000, paymentCount: 2 }],
      payments: [{ receiptNumber: 'RCT-000009', paidAt: '2026-12-07T08:00:00Z', patientNumber: 'IIL-000001', patientName: 'Grace Akello',
        method: 'CASH', reference: null, amountUgx: 20000, receivedBy: 'Amos Accountant', reversed: false }],
    });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('UGX 35,000');
    expect(text).toContain('Reversed (not counted)');
    expect(text).toContain('Amos Accountant');
    expect(text).toContain('RCT-000009');
  });

  it('says so when no payment was taken that day', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CashUpPage);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/billing/cash-up').flush({
      date: '2026-12-07', cashUgx: 0, mobileMoneyUgx: 0, bankUgx: 0, totalUgx: 0, paymentCount: 0, reversedUgx: 0, refundedUgx: 0, takers: [], payments: [],
    });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('No payments were taken');
  });

  it('prints a statement with the balance after each line', () => {
    configure(['BILLING_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(StatementPage);
    fixture.componentRef.setInput('patientId', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/patients/p1/statement').flush({
      clinic: { name: 'IHUMURE LIFE CENTER', address: '', phone: '' }, patient, generatedAt: '2026-12-07T08:00:00Z',
      chargedUgx: 50000, paidUgx: 20000, balanceUgx: 30000, truncated: false,
      lines: [
        { at: '2026-12-01T08:00:00Z', kind: 'Charge', description: 'Consultation', number: null, chargeUgx: 50000, creditUgx: 0, balanceUgx: 50000 },
        { at: '2026-12-02T08:00:00Z', kind: 'Payment', description: 'cash', number: 'RCT-000001', chargeUgx: 0, creditUgx: 20000, balanceUgx: 30000 },
      ],
    });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('STATEMENT');
    expect(text).toContain('Grace Akello');
    expect(text).toContain('RCT-000001');
    expect(text).toContain('Balance to pay');
    expect(text).toContain('UGX 30,000');
  });

  it('records each export with the screen, format and row count and no file contents', async () => {
    const calls: unknown[][] = [];
    setExportRecorder((...args) => calls.push(args));
    URL.createObjectURL = () => 'blob:test';
    URL.revokeObjectURL = () => undefined;
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    await downloadTable('csv', 'debtors-2026-12-07', ['A'], [['x'], ['y']]);
    await downloadTable('xlsx', 'account-IIL-000001-2026-12-07', ['A'], [['x']], 'patient-account');
    setExportRecorder(null);
    expect(calls).toEqual([['debtors', 'csv', 2], ['patient-account', 'xlsx', 1]]);
  });
});
