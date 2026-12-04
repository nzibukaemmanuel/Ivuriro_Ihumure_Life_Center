import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AppointmentService } from './appointment.service';
import { configure } from './appointments.testing';

describe('AppointmentService', () => {
  function setup() {
    configure([]);
    return { service: TestBed.inject(AppointmentService), http: TestBed.inject(HttpTestingController) };
  }

  it('asks for a day, adding the doctor only when one is chosen', () => {
    const { service, http } = setup();
    service.queue({ date: '2026-12-07', providerId: null }).subscribe();
    const all = http.expectOne((r) => r.url === '/api/v1/appointments');
    expect(all.request.params.get('date')).toBe('2026-12-07');
    expect(all.request.params.has('providerId')).toBe(false);
    all.flush({});

    service.queue({ date: '2026-12-07', providerId: 'd1' }).subscribe();
    const one = http.expectOne((r) => r.url === '/api/v1/appointments');
    expect(one.request.params.get('providerId')).toBe('d1');
    one.flush({});
  });

  it('asks for free times between two dates', () => {
    const { service, http } = setup();
    service.availability('d1', '2026-12-07', '2026-12-13').subscribe();
    const req = http.expectOne((r) => r.url === '/api/v1/providers/d1/availability');
    expect(req.request.params.get('from')).toBe('2026-12-07');
    expect(req.request.params.get('to')).toBe('2026-12-13');
    req.flush({});
  });

  it('sends the version with every change so concurrent edits are caught', () => {
    const { service, http } = setup();
    service.checkIn('a1', 2).subscribe();
    expect(http.expectOne('/api/v1/appointments/a1/check-in').request.body).toEqual({ version: 2 });

    service.noShow('a1', 3).subscribe();
    expect(http.expectOne('/api/v1/appointments/a1/no-show').request.body).toEqual({ version: 3 });

    service.cancel('a1', 4, 'Patient called').subscribe();
    expect(http.expectOne('/api/v1/appointments/a1/cancel').request.body).toEqual({ version: 4, reason: 'Patient called' });

    service.reschedule('a1', 5, null, '2026-12-08T06:00:00Z').subscribe();
    expect(http.expectOne('/api/v1/appointments/a1/reschedule').request.body).toEqual({
      version: 5, providerId: null, startsAt: '2026-12-08T06:00:00Z',
    });
  });

  it('books, adds walk-ins and replaces working hours', () => {
    const { service, http } = setup();
    service.book({ patientId: 'p1', providerId: 'd1', startsAt: '2026-12-07T06:00:00Z', reason: null }).subscribe();
    expect(http.expectOne((r) => r.method === 'POST' && r.url === '/api/v1/appointments').request.body.patientId).toBe('p1');

    service.walkIn({ patientId: 'p1', providerId: 'd1', reason: 'Fever' }).subscribe();
    expect(http.expectOne('/api/v1/appointments/walk-in').request.method).toBe('POST');

    service.replaceWorkingHours('d1', []).subscribe();
    const put = http.expectOne('/api/v1/providers/d1/working-hours');
    expect(put.request.method).toBe('PUT');
    expect(put.request.body).toEqual({ blocks: [] });
  });

  it('adds and removes time off', () => {
    const { service, http } = setup();
    service.addTimeOff('d1', { startsAt: 'a', endsAt: 'b', reason: null }).subscribe();
    expect(http.expectOne('/api/v1/providers/d1/time-off').request.method).toBe('POST');
    service.removeTimeOff('d1', 't1').subscribe();
    expect(http.expectOne('/api/v1/providers/d1/time-off/t1').request.method).toBe('DELETE');
  });
});
