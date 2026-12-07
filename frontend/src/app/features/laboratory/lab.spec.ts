import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { configure, menuAction, menuLabels } from '../patients/patients.testing';
import { LabOrder, LabTest, resultText } from './lab.models';
import { LabService } from './lab.service';
import { LabWorklist } from './lab-worklist';
import { VisitLabOrders } from './visit-lab-orders';

const HB: LabTest = { id: 't1', code: 'HB', name: 'Haemoglobin', specimen: 'Blood', unit: 'g/dL', referenceRange: '12 to 17.5 g/dL', numeric: true };
const ORDER: LabOrder = {
  id: 'o1', visitId: 'v1', patient: { id: 'p1', patientNumber: 'IIL-000001', fullName: 'Grace Akello' }, test: HB, priority: 'ROUTINE',
  clinicalNote: 'Fever', status: 'ORDERED', orderedAt: '2026-12-04T08:00:00Z', orderedBy: 'Dr Sarah Atim', collectedAt: null,
  collectedBy: null, result: null, verifiedAt: null, verifiedBy: null, cancelReason: null, version: 0,
};
const RESULTED: LabOrder = {
  ...ORDER, status: 'RESULTED', version: 2,
  result: { value: '9.5', flag: 'LOW', comment: null, resultedAt: '2026-12-04T09:00:00Z', resultedBy: 'Tina Tech' },
};

describe('resultText', () => {
  it('adds the unit to numbers only', () => {
    expect(resultText(RESULTED)).toBe('9.5 g/dL');
    expect(resultText({ ...RESULTED, test: { ...HB, numeric: false }, result: { ...RESULTED.result!, value: 'Positive' } })).toBe('Positive');
    expect(resultText(ORDER)).toBe('—');
  });
});

describe('LabService', () => {
  it('sends the exact bodies the server expects', () => {
    configure([]);
    const service = TestBed.inject(LabService);
    const http = TestBed.inject(HttpTestingController);

    service.order('v1', 't1', 'URGENT', 'Fever').subscribe();
    expect(http.expectOne('/api/v1/visits/v1/lab-orders').request.body).toEqual({ testId: 't1', priority: 'URGENT', note: 'Fever' });

    service.collect(ORDER).subscribe();
    expect(http.expectOne('/api/v1/lab/orders/o1/collect').request.body).toEqual({ version: 0 });

    service.result(RESULTED, '9.5', false, null).subscribe();
    expect(http.expectOne('/api/v1/lab/orders/o1/result').request.body).toEqual({ version: 2, value: '9.5', abnormal: false, comment: null });

    service.verify(RESULTED).subscribe();
    expect(http.expectOne('/api/v1/lab/orders/o1/verify').request.body).toEqual({ version: 2 });

    service.cancel(ORDER, 'Mistake').subscribe();
    expect(http.expectOne('/api/v1/lab/orders/o1/cancel').request.body).toEqual({ version: 0, reason: 'Mistake' });

    service.worklist('VERIFIED').subscribe();
    expect(http.expectOne((r) => r.url === '/api/v1/lab/orders').request.params.get('status')).toBe('VERIFIED');
  });
});

describe('LabWorklist', () => {
  function setup(permissions: string[], orders: LabOrder[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LabWorklist);
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush(orders);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('shows each order with its test, status and normal range', () => {
    const { el } = setup(['LAB_READ'], [ORDER, RESULTED]);
    const text = el.textContent ?? '';
    expect(text).toContain('Grace Akello');
    expect(text).toContain('Haemoglobin');
    expect(text).toContain('Waiting for specimen');
    expect(text).toContain('9.5 g/dL');
    expect(text).toContain('Low');
    expect(text).toContain('12 to 17.5 g/dL');
  });

  it('offers each person only the steps they may take', () => {
    const tech = setup(['LAB_READ', 'LAB_COLLECT', 'LAB_RESULT', 'LAB_VERIFY'], [ORDER, { ...ORDER, id: 'o2', status: 'COLLECTED' }, RESULTED]);
    expect(menuLabels(tech.fixture)).toEqual([['Specimen collected'], ['Enter result'], ['Correct result', 'Verify result']]);
  });

  it('gives a nurse only specimen collection and a plain reader nothing', () => {
    const nurse = setup(['LAB_READ', 'LAB_COLLECT'], [ORDER, RESULTED]);
    expect(menuLabels(nurse.fixture)).toEqual([['Specimen collected']]);
    TestBed.resetTestingModule();
    const reader = setup(['LAB_READ'], [ORDER, RESULTED]);
    expect(menuLabels(reader.fixture)).toEqual([]);
  });

  it('records a collected specimen and reloads', () => {
    const { fixture, http, el } = setup(['LAB_READ', 'LAB_COLLECT'], [ORDER]);
    menuAction(fixture, 'Specimen collected')!.click();
    http.expectOne('/api/v1/lab/orders/o1/collect').flush({ ...ORDER, status: 'COLLECTED', version: 1 });
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush([]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Specimen recorded for Haemoglobin');
  });

  it('asks for a result before saving, then sends it', () => {
    const { fixture, http, el } = setup(['LAB_READ', 'LAB_RESULT'], [{ ...ORDER, status: 'COLLECTED' }]);
    menuAction(fixture, 'Enter result')!.click();
    fixture.detectChanges();
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Save result') as HTMLButtonElement).click();
    fixture.detectChanges();
    http.expectNone((r) => r.url.endsWith('/result'));
    expect(el.textContent).toContain('Enter the result');

    const input = el.querySelector('#val-o1') as HTMLInputElement;
    input.value = '13.2';
    input.dispatchEvent(new Event('input'));
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Save result') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/lab/orders/o1/result');
    expect(req.request.body).toEqual({ version: 0, value: '13.2', abnormal: false, comment: null });
    req.flush({ ...RESULTED, version: 3 });
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush([]);
  });

  it('shows the server reason when a step is refused', () => {
    const { fixture, http, el } = setup(['LAB_READ', 'LAB_VERIFY'], [RESULTED]);
    menuAction(fixture, 'Verify result')!.click();
    http.expectOne('/api/v1/lab/orders/o1/verify').flush(
      { code: 'CONCURRENT_UPDATE', message: 'Someone else changed this order. Reload and try again' }, { status: 409, statusText: 'Conflict' });
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush([RESULTED]);
    fixture.detectChanges();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Someone else changed');
  });
});

describe('VisitLabOrders', () => {
  function setup(permissions: string[], canOrder: boolean, orders: LabOrder[]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(VisitLabOrders);
    fixture.componentRef.setInput('visitId', 'v1');
    fixture.componentRef.setInput('canOrder', canOrder);
    fixture.detectChanges();
    http.expectOne('/api/v1/visits/v1/lab-orders').flush(orders);
    if (permissions.includes('LAB_ORDER')) http.expectOne('/api/v1/lab/tests').flush([HB]);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  it('offers the visit doctor the order form and sends the order', () => {
    const { fixture, http, el } = setup(['LAB_READ', 'LAB_ORDER'], true, []);
    expect(el.textContent).toContain('No tests have been ordered');
    const select = el.querySelector('#lab-test') as HTMLSelectElement;
    select.value = 't1';
    select.dispatchEvent(new Event('change'));
    (el.querySelector('#lab-priority') as HTMLSelectElement).value = 'URGENT';
    (el.querySelector('#lab-priority') as HTMLSelectElement).dispatchEvent(new Event('change'));
    (Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === 'Order test') as HTMLButtonElement).click();
    const req = http.expectOne('/api/v1/visits/v1/lab-orders');
    expect(req.request.body).toEqual({ testId: 't1', priority: 'URGENT', note: null });
    req.flush(ORDER);
    http.expectOne('/api/v1/visits/v1/lab-orders').flush([ORDER]);
    fixture.detectChanges();
    expect(el.textContent).toContain('Haemoglobin ordered');
  });

  it('hides the form from anyone but the visit doctor', () => {
    const { el } = setup(['LAB_READ', 'LAB_ORDER'], false, [ORDER]);
    expect(el.querySelector('#lab-test')).toBeNull();
    expect(el.textContent).toContain('Haemoglobin');
  });

  it('lets the doctor cancel an order that has no result, and a nurse record collection', () => {
    const doctor = setup(['LAB_READ', 'LAB_ORDER'], true, [ORDER, RESULTED]);
    expect(menuLabels(doctor.fixture)).toEqual([['Cancel test']]);
    TestBed.resetTestingModule();
    const nurse = setup(['LAB_READ', 'LAB_COLLECT'], false, [ORDER]);
    expect(menuLabels(nurse.fixture)).toEqual([['Specimen collected']]);
  });
});

describe('Lab worklist search and dates', () => {
  function setup() {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LabWorklist);
    fixture.detectChanges();
    const other: LabOrder = { ...ORDER, id: 'o2', patient: { id: 'p2', patientNumber: 'IIL-000002', fullName: 'Samuel Ssekandi' }, orderedAt: '2026-12-02T08:00:00Z' };
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush([ORDER, other]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, rows: () => el.querySelectorAll('tbody tr').length };
  }

  it('narrows the list by what is typed and restores it when cleared', () => {
    const { fixture, el, rows } = setup();
    expect(rows()).toBe(2);
    const q = el.querySelector('input[type=search]') as HTMLInputElement;
    q.value = 'ssekandi';
    q.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(rows()).toBe(1);
    q.value = 'nobody';
    q.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(rows()).toBe(0);
    expect(el.textContent).toContain('Nothing matches');
    (el.querySelector('button.clear') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(rows()).toBe(2);
  });

  it('narrows the list by the day it was ordered', () => {
    const { fixture, el, rows } = setup();
    const [from, to] = Array.from(el.querySelectorAll<HTMLInputElement>('input[type=date]'));
    from.value = '2026-12-03';
    from.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(rows()).toBe(1);
    expect(to).toBeTruthy();
  });
});

describe('Lab worklist export', () => {
  it('saves exactly the rows on screen as a spreadsheet', async () => {
    configure([]);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(LabWorklist);
    fixture.detectChanges();
    const other: LabOrder = { ...ORDER, id: 'o2', patient: { id: 'p2', patientNumber: 'IIL-000002', fullName: 'Samuel Ssekandi' } };
    http.expectOne((r) => r.url === '/api/v1/lab/orders').flush([ORDER, other]);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    let saved: Blob | null = null;
    URL.createObjectURL = (b: Blob | MediaSource) => { saved = b as Blob; return 'blob:test'; };
    URL.revokeObjectURL = () => undefined;
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);

    const q = el.querySelector('input[type=search]') as HTMLInputElement;
    q.value = 'ssekandi';
    q.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (el.querySelector('button.export') as HTMLButtonElement).click();
    fixture.detectChanges();
    const choose = (label: string) => (Array.from(el.querySelectorAll('[role=menuitem]')).find((i) => i.textContent?.includes(label)) as HTMLButtonElement).click();
    choose('CSV');
    await vi.waitFor(() => expect(saved).not.toBeNull());

    const text = await (saved as unknown as Blob).text();
    expect(text).toContain('Patient number,Patient,Test');
    expect(text).toContain('Samuel Ssekandi');
    expect(text).not.toContain('Grace Akello');

    // The same filtered rows go into an Excel file.
    saved = null;
    (el.querySelector('button.export') as HTMLButtonElement).click();
    fixture.detectChanges();
    choose('Excel');
    await vi.waitFor(() => expect(saved).not.toBeNull());
    expect((saved as unknown as Blob).type).toContain('spreadsheetml.sheet');
    const bytes = new Uint8Array(await (saved as unknown as Blob).arrayBuffer());
    expect(String.fromCharCode(...bytes.subarray(0, 2))).toBe('PK');
  });
});
