import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PatientsList } from './patients-list';
import { PATIENT, SUMMARY, configure, page } from './patients.testing';

describe('PatientsList', () => {
  function setup(permissions: string[] = ['PATIENT_READ']) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PatientsList);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const list = () => http.expectOne((r) => r.url === '/api/v1/patients');
    return { fixture, http, el, list };
  }

  afterEach(() => vi.useRealTimers());

  it('loads active patients on open and shows one row per patient', () => {
    const { fixture, el, list } = setup();
    const req = list();
    expect(req.request.params.get('status')).toBe('ACTIVE');
    req.flush(page([SUMMARY, { ...SUMMARY, id: 'p2', firstName: 'Peter', lastName: 'Mugisha', phone: null }]));
    fixture.detectChanges();

    const rows = el.querySelectorAll('tbody tr');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('Grace Akello');
    expect(rows[0].textContent).toContain('IIL-000001');
    expect(rows[0].textContent).toContain('36 yrs');
    expect(rows[0].textContent).toContain('1 Dec 2026');
    expect(rows[1].textContent).toContain('—'); // missing phone
    expect(el.querySelector('a.who')?.getAttribute('href')).toBe('/patients/p1');
    expect(el.textContent).toContain('Showing 1–2 of 2');
  });

  it('only people allowed to register see the register button', () => {
    const reader = setup(['PATIENT_READ']);
    reader.list().flush(page([]));
    reader.fixture.detectChanges();
    expect(reader.el.querySelector('a[href="/patients/new"]')).toBeNull();
    TestBed.resetTestingModule();

    const desk = setup(['PATIENT_READ', 'PATIENT_WRITE']);
    desk.list().flush(page([]));
    desk.fixture.detectChanges();
    expect(desk.el.querySelector('a[href="/patients/new"]')).toBeTruthy();
  });

  it('waits for typing to pause before searching, and goes back to the first page', () => {
    vi.useFakeTimers();
    const { fixture, el, list } = setup();
    list().flush(page([SUMMARY]));

    const input = el.querySelector('#q') as HTMLInputElement;
    for (const text of ['a', 'ak', 'ake']) {
      input.value = text;
      input.dispatchEvent(new Event('input'));
      vi.advanceTimersByTime(100);
    }
    TestBed.inject(HttpTestingController).expectNone((r) => r.url === '/api/v1/patients'); // still typing

    vi.advanceTimersByTime(300);
    const req = list();
    expect(req.request.params.get('search')).toBe('ake');
    expect(req.request.params.get('page')).toBe('0');
    req.flush(page([]));
    fixture.detectChanges();
    expect(el.textContent).toContain('No patients match your search.');
  });

  it('switches to archived patients', () => {
    const { fixture, el, list } = setup();
    list().flush(page([SUMMARY]));
    const select = el.querySelector('#status') as HTMLSelectElement;
    select.value = 'ARCHIVED';
    select.dispatchEvent(new Event('change'));

    const req = list();
    expect(req.request.params.get('status')).toBe('ARCHIVED');
    req.flush(page([{ ...SUMMARY, status: 'ARCHIVED' }]));
    fixture.detectChanges();
    expect(el.querySelector('app-status-pill')?.textContent).toContain('Archived');
  });

  it('pages forward and back, disabling the buttons at the ends', () => {
    const { fixture, el, list } = setup();
    list().flush(page([PATIENT], 0, 2, 25));
    fixture.detectChanges();
    const [prev, next] = Array.from(el.querySelectorAll<HTMLButtonElement>('.pager button'));
    expect(prev.disabled).toBe(true);
    expect(next.disabled).toBe(false);

    next.click();
    const req = list();
    expect(req.request.params.get('page')).toBe('1');
    req.flush(page([PATIENT], 1, 2, 25));
    fixture.detectChanges();
    expect(el.textContent).toContain('Showing 21–21 of 25');
    expect(next.disabled).toBe(true);
    expect(prev.disabled).toBe(false);
  });

  it('shows a friendly error when loading fails', () => {
    const { fixture, el, list } = setup();
    list().flush({ message: 'secret stack trace' }, { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('Could not load patients.');
    expect(el.textContent).not.toContain('secret stack trace');
  });
});
