import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Dashboard } from './dashboard';

const APPT = (id: string, name: string, status: string, startsAt: string) => ({
  id, patient: { id: 'p' + id, patientNumber: 'IIL-00000' + id, fullName: name }, provider: { id: 'd1', fullName: 'Dr Fidele' },
  startsAt, endsAt: startsAt, status, source: 'BOOKED', reason: 'Fever', checkedInAt: null, version: 1,
});

describe('Dashboard', () => {
  function setup(permissions: string[]) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { hasPermission: (p: string) => permissions.includes(p), user: () => ({ fullName: 'Rita Reception' }) } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Dashboard);
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  const bell = (http: HttpTestingController, unread = 0, items: unknown[] = []) =>
    http.match('/api/v1/notifications').forEach((r) => r.flush({ items, unread }));

  it('greets the signed-in person by name', () => {
    const { el, http } = setup([]);
    bell(http);
    expect(el.querySelector('h1')?.textContent).toContain('Welcome back, Rita Reception');
  });

  it('shows real figures, appointments, patients and doctors for the front desk', () => {
    const { fixture, http, el } = setup(['PATIENT_READ', 'APPOINTMENT_READ', 'SCHEDULE_READ']);
    http.expectOne((r) => r.url === '/api/v1/appointments').flush({
      date: '2026-12-04', counts: { SCHEDULED: 1, CHECKED_IN: 1, COMPLETED: 0, CANCELLED: 0, NO_SHOW: 0 },
      entries: [APPT('2', 'Samuel Ssekandi', 'CHECKED_IN', '2026-12-04T05:30:00Z'), APPT('1', 'Grace Akello', 'SCHEDULED', '2026-12-04T05:00:00Z')],
      truncated: false,
    });
    http.expectOne((r) => r.url === '/api/v1/patients').flush({
      content: [{ id: 'p1', patientNumber: 'IIL-000001', firstName: 'Grace', lastName: 'Akello', sex: 'FEMALE', dateOfBirth: '1990-05-17', ageYears: 36, phone: '0700123456', district: null, status: 'ACTIVE' }],
      page: 0, size: 5, totalElements: 12, totalPages: 3,
    });
    http.expectOne('/api/v1/providers').flush([{ id: 'd1', fullName: 'Dr Fidele' }]);
    bell(http);
    fixture.detectChanges();

    const cards = [...el.querySelectorAll('article.stat')].map((c) => c.textContent ?? '');
    expect(cards.some((c) => c.includes('Patients') && c.includes('12'))).toBe(true);
    expect(cards.some((c) => c.includes('Appointments today') && c.includes('2'))).toBe(true);
    expect(cards.some((c) => c.includes('Doctors') && c.includes('1'))).toBe(true);

    const rows = [...el.querySelectorAll('.timeline li')].map((l) => l.textContent ?? '');
    expect(rows[0]).toContain('Grace Akello');
    expect(rows[1]).toContain('Samuel Ssekandi');
    expect(el.querySelector('tbody')?.textContent).toContain('IIL-000001');
    expect(el.querySelector('.doctors')?.textContent).toContain('2 appointments today');
    expect(el.textContent).toContain('Today at a glance');
  });

  it('asks the server only for what this person may see', () => {
    const { http } = setup(['BILLING_READ']);
    http.expectNone('/api/v1/appointments');
    http.expectNone('/api/v1/patients');
    http.expectNone('/api/v1/visits');
    http.expectNone('/api/v1/reports/summary');
    bell(http);
  });

  it('offers only the shortcuts the person is allowed to use', () => {
    const { fixture, http, el } = setup(['PATIENT_WRITE', 'LAB_READ']);
    bell(http);
    fixture.detectChanges();
    const titles = [...el.querySelectorAll('.quick strong')].map((s) => s.textContent?.trim());
    expect(titles).toEqual(['New Patient', 'Laboratory']);
  });

  it('shows money and stock for someone with the report permission, and the unread count as a filler card', () => {
    const { fixture, http, el } = setup(['REPORT_READ']);
    http.expectOne((r) => r.url === '/api/v1/reports/summary').flush({
      from: '2026-12-01', to: '2026-12-04', activity: { newPatients: 4, visits: 7 },
      appointments: { total: 9, scheduled: 1, checkedIn: 2, completed: 4, cancelled: 1, noShow: 1 },
      lab: { ordered: 5, verified: 3, cancelled: 0 }, pharmacy: { prescriptions: 6, itemsDispensed: 8 },
      money: { chargedUgx: 250000, paidUgx: 180000, cashUgx: 100000, mobileMoneyUgx: 80000, bankUgx: 0, outstandingUgx: 70000 },
      stock: { lowStock: 2, expiringWithin30Days: 1, expired: 0 },
    });
    bell(http, 3);
    fixture.detectChanges();
    const text = el.textContent ?? '';
    expect(text).toContain('Owed to the clinic');
    expect(text).toContain('UGX 70,000');
    expect(text).toContain('Unread notifications');
  });

  it('shows recent notifications as activity, with a link', () => {
    const { fixture, http, el } = setup([]);
    bell(http, 1, [{ id: 'n1', kind: 'LAB_RESULT', title: 'Result ready: HB', link: '/visits/v1', createdAt: '2026-12-04T08:00:00Z', read: false }]);
    fixture.detectChanges();
    expect(el.querySelector('.activity')?.textContent).toContain('Result ready: HB');
    expect(el.querySelector('.activity a')?.getAttribute('href')).toBe('/visits/v1');
  });

  it('says so when a block cannot load', () => {
    const { fixture, http, el } = setup(['PATIENT_READ']);
    http.expectOne((r) => r.url === '/api/v1/patients').flush({}, { status: 500, statusText: 'Server Error' });
    bell(http);
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')?.textContent).toContain('patients');
  });
});
