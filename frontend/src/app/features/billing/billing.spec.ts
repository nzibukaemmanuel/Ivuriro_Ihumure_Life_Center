import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { configure, menuAction, menuLabels, page } from '../patients/patients.testing';
import { AccountPage } from './account';
import { Account, Debtors, Entry, ugx } from './billing.models';
import { BillingService } from './billing.service';
import { DebtorsPage } from './debtors';

const CHARGE: Entry = {
  id: 'e1', type: 'CHARGE', amountUgx: 50000, description: 'Consultation', paymentMethod: null, reference: null,
  reversesId: null, reversed: false, recordedAt: '2026-12-04T08:00:00Z', recordedBy: 'Amos Accountant',
};
const PAYMENT: Entry = {
  ...CHARGE, id: 'e2', type: 'PAYMENT', amountUgx: 20000, description: null, paymentMethod: 'MOBILE_MONEY', reference: 'MTN-77',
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

describe('AccountPage', () => {
  function setup(permissions: string[], account: Account = ACCOUNT) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AccountPage);
    fixture.componentRef.setInput('id', 'p1');
    fixture.detectChanges();
    http.expectOne('/api/v1/billing/patients/p1').flush(account);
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
    expect(menuLabels(fixture).flat()).toEqual([]);
  });

  it('offers the accountant both forms and a reverse button per live entry', () => {
    const { el, fixture } = setup(['BILLING_READ', 'BILLING_WRITE']);
    expect(el.textContent).toContain('Add a charge');
    expect(el.textContent).toContain('Record a payment');
    expect(menuLabels(fixture)).toEqual([['Reverse entry'], ['Reverse entry']]);
  });

  it('does not offer to reverse something already reversed, or a reversal', () => {
    const reversed: Account = {
      ...ACCOUNT,
      entries: [{ ...PAYMENT, id: 'e3', type: 'PAYMENT_REVERSAL', reversesId: 'e2' }, { ...PAYMENT, reversed: true }, CHARGE],
    };
    const { fixture } = setup(['BILLING_READ', 'BILLING_WRITE'], reversed);
    expect(menuLabels(fixture).flat()).toEqual(['Reverse entry']);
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
    fixture.detectChanges();
    expect(el.textContent).toContain('Payment of UGX 10,000 recorded');
    expect(el.textContent).toContain('UGX 20,000');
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
  });

  it('says nothing is owed and hides the payment form when the balance is zero', () => {
    const { el } = setup(['BILLING_READ', 'BILLING_WRITE'], { ...ACCOUNT, paidUgx: 50000, balanceUgx: 0 });
    expect(el.textContent).toContain('Nothing owed');
    expect(el.textContent).toContain('nothing to pay');
  });
});
