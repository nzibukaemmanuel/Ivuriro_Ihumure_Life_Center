import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { configure, menuAction, menuLabels } from '../patients/patients.testing';
import { Batch, Drug, Prescription, directions, drugLabel } from './pharmacy.models';
import { PharmacyService } from './pharmacy.service';
import { PharmacyWorklist } from './pharmacy-worklist';
import { StockPage } from './stock-page';
import { VisitPrescriptions } from './visit-prescriptions';

const PARA = { id: 'd1', code: 'PARA500', name: 'Paracetamol', form: 'Tablet', strength: '500 mg', unit: 'tablet' };
const DRUG: Drug = { ...PARA, reorderLevel: 200, onHand: 150, expired: 20, nextExpiry: '2027-03-01', low: true };
const BATCH: Batch = {
  id: 'b1', batchNumber: 'P-001', expiryDate: '2027-03-01', quantityReceived: 500, quantityOnHand: 150, supplier: 'JMS',
  receivedAt: '2026-12-01T08:00:00Z', receivedBy: 'Pam Pharmacist', expired: false,
};
const RX: Prescription = {
  id: 'r1', visitId: 'v1', patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' }, prescribedBy: 'Dr Sarah Atim',
  createdAt: '2026-12-04T08:00:00Z', notes: null, status: 'PENDING', cancelReason: null, allergyWarnings: [],
  items: [{ id: 'i1', drug: PARA, dose: '1 tablet', frequency: 'Three times a day', durationDays: 5, quantity: 15, instructions: 'After food',
    status: 'PENDING', dispensedAt: null, dispensedBy: null, batches: [] }],
};

describe('pharmacy helpers', () => {
  it('writes readable labels and directions', () => {
    expect(drugLabel(PARA)).toBe('Paracetamol 500 mg');
    expect(drugLabel({ name: 'Oral rehydration salts', strength: null })).toBe('Oral rehydration salts');
    expect(directions(RX.items[0])).toBe('1 tablet, three times a day for 5 days');
    expect(directions({ ...RX.items[0], durationDays: 1 })).toContain('for 1 day');
  });
});

describe('PharmacyService', () => {
  it('sends the exact bodies the server expects', () => {
    configure([]);
    const service = TestBed.inject(PharmacyService);
    const http = TestBed.inject(HttpTestingController);

    service.receive('d1', 'P-001', '2027-03-01', 100, null).subscribe();
    expect(http.expectOne('/api/v1/pharmacy/stock/receive').request.body)
      .toEqual({ drugId: 'd1', batchNumber: 'P-001', expiryDate: '2027-03-01', quantity: 100, supplier: null });

    service.adjust('b1', -3, 'Damaged').subscribe();
    expect(http.expectOne('/api/v1/pharmacy/stock/batches/b1/adjust').request.body).toEqual({ delta: -3, reason: 'Damaged' });

    service.prescribe('v1', null, [{ drugId: 'd1', dose: '1', frequency: 'Daily', durationDays: 3, quantity: 3, instructions: null }]).subscribe();
    expect(http.expectOne('/api/v1/visits/v1/prescriptions').request.body.items.length).toBe(1);

    service.cancel('r1', 'Wrong patient').subscribe();
    expect(http.expectOne('/api/v1/pharmacy/prescriptions/r1/cancel').request.body).toEqual({ reason: 'Wrong patient' });

    service.dispense('i1').subscribe();
    expect(http.expectOne('/api/v1/pharmacy/prescription-items/i1/dispense').request.method).toBe('POST');

    service.prescriptions(true).subscribe();
    expect(http.expectOne((r) => r.url === '/api/v1/pharmacy/prescriptions').request.params.get('finished')).toBe('true');
  });
});

describe('PharmacyWorklist', () => {
  function setup(permissions: string[], list: Prescription[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PharmacyWorklist);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/pharmacy/prescriptions').flush(list);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('lists each medicine for each patient with directions and quantity', () => {
    const { el } = setup(['PHARMACY_READ'], [RX]);
    const text = el.textContent ?? '';
    expect(text).toContain('Grace Akello');
    expect(text).toContain('Paracetamol 500 mg');
    expect(text).toContain('1 tablet, three times a day for 5 days');
    expect(text).toContain('15 tablets');
  });

  it('offers dispensing only to people allowed to dispense', () => {
    expect(menuLabels(setup(['PHARMACY_READ', 'PHARMACY_DISPENSE'], [RX]).fixture)).toEqual([['Dispense']]);
    TestBed.resetTestingModule();
    expect(menuLabels(setup(['PHARMACY_READ'], [RX]).fixture)).toEqual([]);
  });

  it('dispenses and says which batches the stock came from', () => {
    const { fixture, http, el } = setup(['PHARMACY_READ', 'PHARMACY_DISPENSE'], [RX]);
    menuAction(fixture, 'Dispense')!.click();
    http.expectOne('/api/v1/pharmacy/prescription-items/i1/dispense').flush({
      ...RX, status: 'DISPENSED',
      items: [{ ...RX.items[0], status: 'DISPENSED', batches: [{ batchNumber: 'SOON', expiryDate: '2027-01-01', quantity: 5 }, { batchNumber: 'LATE', expiryDate: '2027-06-01', quantity: 10 }] }],
    });
    http.expectOne((r) => r.url === '/api/v1/pharmacy/prescriptions').flush([]);
    fixture.detectChanges();
    expect(el.textContent).toContain('dispensed to Grace Akello from batch SOON (5), batch LATE (10)');
  });

  it('shows why stock could not be dispensed', () => {
    const { fixture, http, el } = setup(['PHARMACY_READ', 'PHARMACY_DISPENSE'], [RX]);
    menuAction(fixture, 'Dispense')!.click();
    http.expectOne('/api/v1/pharmacy/prescription-items/i1/dispense').flush(
      { code: 'INSUFFICIENT_STOCK', message: 'Only 4 tablet(s) of Paracetamol 500 mg in stock, and 15 are needed. Expired stock is not counted' },
      { status: 409, statusText: 'Conflict' });
    http.expectOne((r) => r.url === '/api/v1/pharmacy/prescriptions').flush([RX]);
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Only 4 tablet(s)');
  });

  it('shows only the pending medicines in the open view', () => {
    const done = { ...RX.items[0], id: 'i2', status: 'DISPENSED' as const };
    const { el } = setup(['PHARMACY_READ'], [{ ...RX, items: [RX.items[0], done] }]);
    expect(el.querySelectorAll('tbody tr').length).toBe(1);
  });
});

describe('StockPage', () => {
  function setup(permissions: string[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(StockPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/pharmacy/drugs').flush([DRUG, { ...DRUG, id: 'd2', code: 'ORS', name: 'Oral rehydration salts', strength: null, onHand: 0, expired: 0, nextExpiry: null }]);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('shows what is on hand, what has expired and what is running low', () => {
    const { el } = setup(['PHARMACY_READ']);
    const text = el.textContent ?? '';
    expect(text).toContain('Paracetamol 500 mg');
    expect(text).toContain('150');
    expect(text).toContain('Low');
    expect(text).toContain('Out of stock');
  });

  it('lets only stock keepers receive stock', () => {
    expect(menuLabels(setup(['PHARMACY_READ']).fixture)[0]).toEqual(['Show batches']);
    TestBed.resetTestingModule();
    const keeper = setup(['PHARMACY_READ', 'PHARMACY_STOCK']);
    expect(menuLabels(keeper.fixture)[0]).toEqual(['Show batches', 'Receive stock']);
    expect(keeper.el.textContent).toContain('Receive stock');
  });

  it('opens a medicine to show its batches and expiry dates', () => {
    const { fixture, http, el } = setup(['PHARMACY_READ']);
    menuAction(fixture, 'Show batches')!.click();
    http.expectOne('/api/v1/pharmacy/drugs/d1/batches').flush([BATCH, { ...BATCH, id: 'b2', batchNumber: 'OLD', expired: true }]);
    fixture.detectChanges();
    expect(el.textContent).toContain('P-001');
    expect(el.textContent).toContain('(expired)');
  });

  it('checks the receive form, then sends it', () => {
    const { fixture, http, el } = setup(['PHARMACY_READ', 'PHARMACY_STOCK']);
    menuAction(fixture, 'Receive stock')!.click();
    fixture.detectChanges();
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Receive') as HTMLButtonElement).click();
    fixture.detectChanges();
    http.expectNone((r) => r.url.endsWith('/receive'));
    expect(el.textContent).toContain('Enter the batch number');

    const set = (selector: string, value: string) => {
      const input = el.querySelector(selector) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('change'));
    };
    set('#rc-batch', 'P-009');
    set('#rc-expiry', '2027-05-01');
    set('#rc-qty', '120');
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Receive') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/pharmacy/stock/receive');
    expect(req.request.body).toEqual({ drugId: 'd1', batchNumber: 'P-009', expiryDate: '2027-05-01', quantity: 120, supplier: null });
    req.flush(BATCH);
    http.expectOne('/api/v1/pharmacy/drugs').flush([DRUG]);
  });
});

describe('VisitPrescriptions', () => {
  function setup(permissions: string[], canPrescribe: boolean, list: Prescription[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VisitPrescriptions);
    fixture.componentRef.setInput('visitId', 'v1');
    fixture.componentRef.setInput('canPrescribe', canPrescribe);
    fixture.detectChanges();
    http.expectOne('/api/v1/visits/v1/prescriptions').flush(list);
    if (permissions.includes('RX_WRITE')) http.expectOne('/api/v1/pharmacy/drugs').flush([DRUG]);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  const fill = (el: HTMLElement, selector: string, value: string) => {
    const input = el.querySelector(selector) as HTMLInputElement | HTMLSelectElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('change'));
  };
  const click = (el: HTMLElement, text: string) =>
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === text) as HTMLButtonElement).click();

  it('builds a prescription from several medicines and sends it, showing allergy warnings', () => {
    const { fixture, http, el } = setup(['PHARMACY_READ', 'RX_WRITE'], true, []);
    expect(el.textContent).toContain('No medicines have been prescribed');

    click(el, 'Add medicine');
    fixture.detectChanges();
    expect(el.textContent).toContain('Choose a medicine');

    fill(el, '#rx-drug', 'd1');
    fill(el, '#rx-dose', '1 tablet');
    fill(el, '#rx-freq', 'Three times a day');
    fill(el, '#rx-days', '5');
    fill(el, '#rx-qty', '15');
    click(el, 'Add medicine');
    fixture.detectChanges();
    expect(el.querySelector('.drafts')?.textContent).toContain('Paracetamol 500 mg');

    click(el, 'Send prescription');
    const req = http.expectOne('/api/v1/visits/v1/prescriptions');
    expect(req.request.body.items).toEqual([{ drugId: 'd1', dose: '1 tablet', frequency: 'Three times a day', durationDays: 5, quantity: 15, instructions: null }]);
    req.flush({ ...RX, allergyWarnings: ['The patient has a recorded allergy to paracetamol, and Paracetamol was prescribed'] });
    http.expectOne('/api/v1/visits/v1/prescriptions').flush([RX]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Prescription sent to the pharmacy');
    expect(el.querySelector('[aria-label="Allergy warnings"]')?.textContent).toContain('recorded allergy');
  });

  it('hides the form from anyone but the visit doctor', () => {
    const { el } = setup(['PHARMACY_READ', 'RX_WRITE'], false, [RX]);
    expect(el.querySelector('#rx-drug')).toBeNull();
    expect(el.textContent).toContain('Paracetamol 500 mg');
  });

  it('lets the doctor cancel a prescription that is not yet being dispensed', () => {
    const doctor = setup(['PHARMACY_READ', 'RX_WRITE'], true, [RX, { ...RX, id: 'r2', status: 'PARTIAL' }]);
    expect(menuLabels(doctor.fixture)).toEqual([['Cancel prescription'], []].filter((l) => l.length > 0));
    TestBed.resetTestingModule();
    const nurse = setup(['PHARMACY_READ'], false, [RX]);
    expect(menuLabels(nurse.fixture)).toEqual([]);
  });
});
