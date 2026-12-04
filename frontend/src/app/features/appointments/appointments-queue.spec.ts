import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { menuAction } from '../patients/patients.testing';
import { AppointmentsQueue } from './appointments-queue';
import { APPOINTMENT, DOCTOR, configure, queue } from './appointments.testing';

/** "Now" is 08:00 Kampala (05:00Z) on the day of the fixture appointment, which is at 09:00. */
const NOW = new Date('2026-12-07T05:00:00Z');

describe('AppointmentsQueue', () => {
  beforeEach(() => vi.useFakeTimers({ toFake: ['Date'], now: NOW }));
  afterEach(() => vi.useRealTimers());

  function setup(permissions: string[], entries = [APPOINTMENT]) {
    configure(permissions);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AppointmentsQueue);
    fixture.componentRef.setInput('date', '2026-12-07');
    fixture.detectChanges();
    http.expectOne('/api/v1/providers').flush([DOCTOR]);
    http.expectOne((r) => r.url === '/api/v1/appointments').flush(queue(entries));
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const button = (text: string) => ([...el.querySelectorAll('button, a.btn')].find((b) => b.textContent?.trim().endsWith(text)) as HTMLElement | undefined) ?? menuAction(fixture, text);
    return { fixture, http, el, button };
  }

  it('shows the chosen day with one row per appointment, in clinic time', () => {
    const { el } = setup(['APPOINTMENT_READ', 'PATIENT_READ']);
    expect(el.textContent).toContain('Mon, 7 Dec 2026');
    const row = el.querySelector('tbody tr') as HTMLElement;
    expect(row.textContent).toContain('09:00–09:30');
    expect(row.textContent).toContain('Grace Akello');
    expect(row.textContent).toContain('Expected');
    expect(row.textContent).toContain('Fever for three days');
    expect(el.querySelector('a.who')?.getAttribute('href')).toBe('/patients/p1');
  });

  it('shows counts per status and filters the list by one', () => {
    const waiting = { ...APPOINTMENT, id: 'a2', status: 'CHECKED_IN' as const, checkedInAt: '2026-12-07T05:30:00Z' };
    const { fixture, el, button } = setup(['APPOINTMENT_READ'], [APPOINTMENT, waiting]);
    expect(el.querySelectorAll('tbody tr').length).toBe(2);
    expect(el.querySelector('.chips')?.textContent).toContain('Waiting 1');
    expect(el.textContent).toContain('since 08:30');

    button('Waiting 1')!.click();
    fixture.detectChanges();
    expect(el.querySelectorAll('tbody tr').length).toBe(1);
    expect(el.querySelector('tbody')?.textContent).toContain('Waiting');
  });

  it('checks a patient in with the version it was loaded with, then reloads', () => {
    const { fixture, http, el, button } = setup(['APPOINTMENT_READ', 'APPOINTMENT_CHECKIN']);
    button('Check in')!.click();
    const req = http.expectOne('/api/v1/appointments/a1/check-in');
    expect(req.request.body).toEqual({ version: 2 });
    req.flush({ ...APPOINTMENT, status: 'CHECKED_IN' });
    http.expectOne((r) => r.url === '/api/v1/appointments').flush(queue([{ ...APPOINTMENT, status: 'CHECKED_IN', checkedInAt: NOW.toISOString(), version: 3 }]));
    fixture.detectChanges();
    expect(el.textContent).toContain('Grace Akello is checked in.');
    expect(el.querySelector('tbody')?.textContent).toContain('Waiting');
  });

  it('does not offer no-show before the appointment time', () => {
    const { button } = setup(['APPOINTMENT_READ', 'APPOINTMENT_CHECKIN']);
    expect(button('Check in')).toBeTruthy();
    expect(button('Mark no-show')).toBeUndefined();
  });

  it('offers no-show once the time has passed', () => {
    const late = { ...APPOINTMENT, startsAt: '2026-12-07T04:00:00Z', endsAt: '2026-12-07T04:30:00Z' };
    const { http, button } = setup(['APPOINTMENT_READ', 'APPOINTMENT_CHECKIN'], [late]);
    button('Mark no-show')!.click();
    expect(http.expectOne('/api/v1/appointments/a1/no-show').request.body).toEqual({ version: 2 });
  });

  it('shows each role only the actions it may take', () => {
    const nurse = setup(['APPOINTMENT_READ', 'APPOINTMENT_CHECKIN']);
    expect(nurse.button('Cancel appointment')).toBeUndefined();
    expect(nurse.button('Reschedule')).toBeUndefined();
    expect(nurse.button('Book appointment')).toBeUndefined();
    expect(nurse.button('Walk-in')).toBeTruthy();
    TestBed.resetTestingModule();

    const doctor = setup(['APPOINTMENT_READ', 'APPOINTMENT_WRITE']);
    expect(doctor.button('Check in')).toBeUndefined();
    expect(doctor.button('Cancel appointment')).toBeTruthy();
    expect(doctor.button('Reschedule')?.getAttribute('href')).toBe('/appointments/a1/reschedule');
    expect(doctor.button('Book appointment')).toBeTruthy();
    expect(doctor.button('Walk-in')).toBeUndefined();
  });

  it('will not cancel without a reason, and sends it with the version when given', () => {
    const { fixture, http, el, button } = setup(['APPOINTMENT_READ', 'APPOINTMENT_WRITE']);
    button('Cancel appointment')!.click();
    fixture.detectChanges();

    (el.querySelector('form.cancel') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone('/api/v1/appointments/a1/cancel');
    expect(el.textContent).toContain('A reason is required.');

    const input = el.querySelector('#reason-a1') as HTMLInputElement;
    input.value = 'Patient called to cancel';
    input.dispatchEvent(new Event('input'));
    (el.querySelector('form.cancel') as HTMLFormElement).dispatchEvent(new Event('submit'));
    const req = http.expectOne('/api/v1/appointments/a1/cancel');
    expect(req.request.body).toEqual({ version: 2, reason: 'Patient called to cancel' });
  });

  it('explains a conflict in plain words and reloads the list', () => {
    const { fixture, http, el, button } = setup(['APPOINTMENT_READ', 'APPOINTMENT_CHECKIN']);
    button('Check in')!.click();
    http.expectOne('/api/v1/appointments/a1/check-in').flush(
      { code: 'CONCURRENT_UPDATE', message: 'This record was changed by someone else.' },
      { status: 409, statusText: 'Conflict' },
    );
    http.expectOne((r) => r.url === '/api/v1/appointments').flush(queue([APPOINTMENT]));
    fixture.detectChanges();
    expect(el.querySelector('.banner.error')?.textContent).toContain('changed by someone else');
  });

  it('asks for the next day when the arrow is pressed', () => {
    const { fixture, http, button } = setup(['APPOINTMENT_READ']);
    (button('›') as HTMLElement).click();
    fixture.detectChanges();
    const req = http.expectOne((r) => r.url === '/api/v1/appointments');
    expect(req.request.params.get('date')).toBe('2026-12-08');
  });
});
