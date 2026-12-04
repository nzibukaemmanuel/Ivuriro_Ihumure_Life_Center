import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { Router } from '@angular/router';
import { SUMMARY } from '../patients/patients.testing';
import { AppointmentBook } from './appointment-book';
import { APPOINTMENT, DOCTOR, configure } from './appointments.testing';
import { PatientPicker } from './patient-picker';

/** 12:00 Kampala on Friday 4 Dec 2026. */
const NOW = new Date('2026-12-04T09:00:00Z');
const AVAILABILITY = {
  provider: DOCTOR,
  days: [
    { date: '2026-12-04', slots: [] },
    { date: '2026-12-05', slots: [] },
    { date: '2026-12-07', slots: [{ start: '2026-12-07T05:00:00Z', end: '2026-12-07T05:30:00Z' }, { start: '2026-12-07T05:30:00Z', end: '2026-12-07T06:00:00Z' }] },
    { date: '2026-12-08', slots: [{ start: '2026-12-08T05:00:00Z', end: '2026-12-08T05:30:00Z' }] },
  ],
};

describe('AppointmentBook', () => {
  beforeEach(() => vi.useFakeTimers({ toFake: ['Date'], now: NOW }));
  afterEach(() => vi.useRealTimers());

  function setup(id?: string) {
    configure(['APPOINTMENT_WRITE', 'PATIENT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AppointmentBook);
    if (id) {
      fixture.componentRef.setInput('id', id);
    }
    fixture.detectChanges();
    http.expectOne('/api/v1/providers').flush([DOCTOR]);
    fixture.detectChanges(); // render the doctor options
    const el = fixture.nativeElement as HTMLElement;
    const chooseDoctor = () => {
      const select = el.querySelector('#provider') as HTMLSelectElement;
      select.value = 'd1';
      select.dispatchEvent(new Event('change'));
      fixture.detectChanges();
    };
    const slotButtons = () => [...el.querySelectorAll('.slot')] as HTMLButtonElement[];
    return { fixture, http, el, chooseDoctor, slotButtons };
  }

  it('shows free times for seven days once a doctor is chosen, on the first day that has any', () => {
    const { fixture, http, el, chooseDoctor, slotButtons } = setup();
    http.expectNone((r) => r.url.endsWith('/availability')); // nothing to ask until a doctor is chosen
    chooseDoctor();
    const req = http.expectOne((r) => r.url === '/api/v1/providers/d1/availability');
    expect(req.request.params.get('from')).toBe('2026-12-04');
    expect(req.request.params.get('to')).toBe('2026-12-10');
    req.flush(AVAILABILITY);
    fixture.detectChanges();

    expect(slotButtons().map((b) => b.textContent?.trim())).toEqual(['08:00', '08:30']); // 05:00Z is 08:00 in Kampala
    const days = [...el.querySelectorAll('.days .chip')] as HTMLButtonElement[];
    expect(days.map((d) => d.disabled)).toEqual([true, true, false, false]); // days with nothing free cannot be chosen
  });

  it('will not book until a patient and a time are chosen', () => {
    const { fixture, http, el, chooseDoctor, slotButtons } = setup();
    chooseDoctor();
    http.expectOne((r) => r.url.endsWith('/availability')).flush(AVAILABILITY);
    fixture.detectChanges();
    const save = [...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Book appointment')) as HTMLButtonElement;
    expect(save.disabled).toBe(true);

    fixture.debugElement.query(By.directive(PatientPicker)).componentInstance.picked.emit(SUMMARY);
    fixture.detectChanges();
    expect(save.disabled).toBe(true); // a patient but no time yet

    slotButtons()[1].click();
    fixture.detectChanges();
    expect(save.disabled).toBe(false);
  });

  it('books the chosen time and goes to that day', () => {
    const { fixture, http, el, chooseDoctor, slotButtons } = setup();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    chooseDoctor();
    http.expectOne((r) => r.url.endsWith('/availability')).flush(AVAILABILITY);
    fixture.detectChanges();
    fixture.debugElement.query(By.directive(PatientPicker)).componentInstance.picked.emit(SUMMARY);
    slotButtons()[1].click();
    const reason = el.querySelector('#reason') as HTMLInputElement;
    reason.value = ' Fever ';
    reason.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    ([...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Book appointment')) as HTMLButtonElement).click();
    const post = http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/appointments');
    expect(post.request.body).toEqual({ patientId: 'p1', providerId: 'd1', startsAt: '2026-12-07T05:30:00Z', reason: 'Fever' });
    post.flush({ ...APPOINTMENT, startsAt: '2026-12-07T05:30:00Z' });
    expect(navigate).toHaveBeenCalledWith(['/appointments'], { queryParams: { date: '2026-12-07' } });
  });

  it('when someone else took the time, says so and shows what is free now', () => {
    const { fixture, http, el, chooseDoctor, slotButtons } = setup();
    chooseDoctor();
    http.expectOne((r) => r.url.endsWith('/availability')).flush(AVAILABILITY);
    fixture.detectChanges();
    fixture.debugElement.query(By.directive(PatientPicker)).componentInstance.picked.emit(SUMMARY);
    slotButtons()[0].click();
    fixture.detectChanges();
    ([...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Book appointment')) as HTMLButtonElement).click();
    http.expectOne((r) => r.method === 'POST').flush(
      { code: 'SLOT_TAKEN', message: 'That time has just been taken. Please choose another.' },
      { status: 409, statusText: 'Conflict' },
    );
    const fresh = { ...AVAILABILITY, days: AVAILABILITY.days.map((d) => ({ ...d, slots: d.slots.slice(1) })) };
    http.expectOne((r) => r.url.endsWith('/availability')).flush(fresh);
    fixture.detectChanges();

    expect(el.querySelector('.banner.error')?.textContent).toContain('just been taken');
    expect(slotButtons().length).toBe(1);
  });

  it('moves an existing appointment, keeping its doctor, and sends its version', () => {
    const { fixture, http, el, slotButtons } = setup('a1');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    http.expectOne('/api/v1/appointments/a1').flush(APPOINTMENT);
    fixture.detectChanges();
    expect(el.textContent).toContain('Grace Akello');
    expect(el.querySelector('app-patient-picker')).toBeNull(); // the patient cannot be changed by moving

    const req = http.expectOne((r) => r.url === '/api/v1/providers/d1/availability');
    expect(req.request.params.get('from')).toBe('2026-12-07');
    req.flush(AVAILABILITY);
    fixture.detectChanges();
    slotButtons()[1].click();
    fixture.detectChanges();
    ([...el.querySelectorAll('button')].find((b) => b.textContent?.includes('Move appointment')) as HTMLButtonElement).click();

    const post = http.expectOne('/api/v1/appointments/a1/reschedule');
    expect(post.request.body).toEqual({ version: 2, providerId: null, startsAt: '2026-12-07T05:30:00Z' });
    post.flush({ ...APPOINTMENT, startsAt: '2026-12-07T05:30:00Z' });
    expect(navigate).toHaveBeenCalled();
  });
});
