import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { addDays, todayInClinic } from '../../core/clinic-time';
import { configure, page } from '../patients/patients.testing';
import { AuditEntry, AuditFilterOptions } from './audit.models';
import { AuditPage } from './audit-page';
import { AuditService, actionLabel, detailPairs } from './audit.service';

const OPTIONS: AuditFilterOptions = {
  actions: ['PATIENT_REGISTERED', 'LOGIN_FAILED'],
  entityTypes: ['PATIENT'],
  actors: [{ id: 'u1', name: 'Rita Reception' }],
};
const REGISTERED: AuditEntry = {
  id: 'a1', occurredAt: '2026-12-07T08:30:15Z', actorId: 'u1', actorName: 'Rita Reception', action: 'PATIENT_REGISTERED',
  entityType: 'PATIENT', entityId: '11111111-2222-3333-4444-555555555555', ipAddress: '10.0.0.5', details: { patientNumber: 'P-0001' },
};
const FAILED: AuditEntry = {
  id: 'a2', occurredAt: '2026-12-07T08:00:00Z', actorId: null, actorName: null, action: 'LOGIN_FAILED',
  entityType: 'USER', entityId: null, ipAddress: '10.0.0.9', details: null,
};

describe('audit helpers', () => {
  it('turns codes into readable words', () => {
    expect(actionLabel('PATIENT_REGISTERED')).toBe('Registered a new patient');
    expect(actionLabel('REPORT_VIEWED')).toBe('Opened the Reports page');
    expect(actionLabel('SOMETHING_NEW')).toBe('Something new');
    expect(detailPairs({ rows: '12', patientNumber: 'P-0001', patientId: '11111111-2222-3333-4444-555555555555' })).toEqual(['Rows: 12', 'Patient number: P-0001']);
    expect(detailPairs(null)).toEqual([]);
  });
});

describe('AuditService', () => {
  it('asks for whole clinic days, newest first, and leaves unset filters out', () => {
    configure([]);
    const service = TestBed.inject(AuditService);
    const http = TestBed.inject(HttpTestingController);
    service.list({ action: 'LOGIN_FAILED', from: '2026-12-01', to: '2026-12-02', page: 1, size: 25 }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/v1/audit-logs');
    expect(req.request.params.get('action')).toBe('LOGIN_FAILED');
    expect(req.request.params.has('actorId')).toBe(false);
    expect(req.request.params.get('from')).toBe('2026-11-30T21:00:00.000Z');
    expect(req.request.params.get('to')).toBe('2026-12-02T21:00:00.000Z');
    expect(req.request.params.get('sort')).toBe('occurredAt,desc');
    req.flush(page([]));
  });
});

describe('AuditPage', () => {
  function setup(rows: AuditEntry[] = [REGISTERED, FAILED]) {
    configure(['AUDIT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AuditPage);
    fixture.detectChanges();
    http.expectOne('/api/v1/audit-logs/filters').flush(OPTIONS);
    const first = http.expectOne((r) => r.url === '/api/v1/audit-logs');
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, http, el, first, rows, flush: () => { first.flush(page(rows)); fixture.detectChanges(); } };
  }

  it('shows 10 rows to begin with, and a different number per page when asked, from the first page again', () => {
    const { fixture, http, el, first, flush } = setup();
    expect(first.request.params.get('size')).toBe('10');
    flush();
    const choice = el.querySelector('app-page-size select') as HTMLSelectElement;
    expect([...choice.options].map((o) => o.value)).toEqual(['10', '25', '50', '100']);
    choice.value = '50';
    choice.dispatchEvent(new Event('change'));
    const again = http.expectOne((r) => r.url === '/api/v1/audit-logs');
    expect(again.request.params.get('size')).toBe('50');
    expect(again.request.params.get('page')).toBe('0');
    again.flush(page([REGISTERED]));
    fixture.detectChanges();
    expect((el.querySelector('app-page-size select') as HTMLSelectElement).value).toBe('50');
  });

  it('starts on the last seven days and shows who did what, with the system and removed accounts named', () => {
    const { first, flush, el } = setup();
    expect(first.request.params.get('from')).toBe(new Date(`${addDays(todayInClinic(), -6)}T00:00:00+03:00`).toISOString());
    flush();
    const rows = el.querySelectorAll('tbody tr');
    expect(rows[0].textContent).toContain('Rita Reception');
    expect(rows[0].textContent).toContain('Registered a new patient');
    expect(rows[0].textContent).not.toContain('PATIENT');
    expect(rows[0].textContent).not.toContain('11111111');
    expect(rows[0].textContent).not.toContain('10.0.0.5');
    expect(rows[1].textContent).toContain('System');
    expect(el.querySelector('select#action')?.textContent).toContain('Failed to sign in');
    expect(el.textContent).not.toContain('IP address');
  });

  it('shows the recorded details only when asked', () => {
    const { flush, el, fixture } = setup();
    flush();
    expect(el.textContent).not.toContain('Patient number: P-0001');
    (el.querySelector('button.link') as HTMLButtonElement).click();
    fixture.detectChanges();
    expect(el.textContent).toContain('Patient number: P-0001');
  });

  it('reloads from the first page when a filter changes', () => {
    const { flush, el, fixture, http } = setup();
    flush();
    const select = el.querySelector('select#action') as HTMLSelectElement;
    select.value = 'LOGIN_FAILED';
    select.dispatchEvent(new Event('change'));
    const req = http.expectOne((r) => r.url === '/api/v1/audit-logs');
    expect(req.request.params.get('action')).toBe('LOGIN_FAILED');
    expect(req.request.params.get('page')).toBe('0');
    req.flush(page([FAILED]));
    fixture.detectChanges();
    expect(el.querySelectorAll('tbody tr').length).toBe(1);
  });

  it('does not call the server when the dates are the wrong way round', () => {
    const { flush, el, fixture, http } = setup();
    flush();
    const from = el.querySelector('input#from') as HTMLInputElement;
    from.value = '2999-01-01';
    from.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    http.expectNone((r) => r.url === '/api/v1/audit-logs');
    expect(el.textContent).toContain('"From" must not be after "To"');
  });

  it('says so when nothing matches', () => {
    const { first, el, fixture } = setup([]);
    first.flush(page([]));
    fixture.detectChanges();
    expect(el.textContent).toContain('No entries match these filters.');
  });
});
