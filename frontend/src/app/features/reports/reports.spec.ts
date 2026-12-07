import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { NotificationService } from '../../core/notifications/notification.service';
import { Shell } from '../../layout/shell/shell';
import { configure } from '../patients/patients.testing';
import { ReportsPage } from './reports-page';
import { Report } from './reports.models';

const REPORT: Report = {
  from: '2026-12-01', to: '2026-12-04',
  activity: { newPatients: 4, visits: 7 },
  appointments: { total: 9, scheduled: 1, checkedIn: 2, completed: 4, cancelled: 1, noShow: 1 },
  lab: { ordered: 5, verified: 3, cancelled: 0 },
  pharmacy: { prescriptions: 6, itemsDispensed: 8 },
  money: { chargedUgx: 250000, paidUgx: 180000, cashUgx: 100000, mobileMoneyUgx: 80000, bankUgx: 0, outstandingUgx: 70000 },
  stock: { lowStock: 2, expiringWithin30Days: 1, expired: 0 },
  doctors: [{ id: 'd1', name: 'Dr Okello', patientsSeen: 5, consultationsCompleted: 4, labTestsOrdered: 3, prescriptionsWritten: 2 }],
};

describe('ReportsPage', () => {
  function setup() {
    configure(['REPORT_READ']);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ReportsPage);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, http, el };
  }

  it('loads this month by default and shows the figures', () => {
    const { fixture, http, el } = setup();
    const req = http.expectOne((r) => r.url === '/api/v1/reports/summary');
    expect(req.request.params.get('from')).toMatch(/^\d{4}-\d{2}-01$/);
    expect(req.request.params.get('to')).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    req.flush(REPORT);
    fixture.detectChanges();
    const text = el.textContent ?? '';
    expect(text).toContain('UGX 250,000');
    expect(text).toContain('UGX 70,000');
    expect(text).toContain('Mobile money');
    expect(text).toContain('Medicines low');
  });

  it('refuses an end date before the start date without calling the server', () => {
    const { fixture, http, el } = setup();
    http.expectOne((r) => r.url === '/api/v1/reports/summary').flush(REPORT);
    const component = fixture.componentInstance as unknown as { range: { patchValue: (v: object) => void } };
    component.range.patchValue({ from: '2026-12-04', to: '2026-12-01' });
    (el.querySelector('form.range') as HTMLFormElement).dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    http.expectNone((r) => r.url === '/api/v1/reports/summary');
    expect(el.querySelector('[role=alert]')?.textContent).toContain('cannot be before');
  });

  it('shows the server reason when the report is refused', () => {
    const { fixture, http, el } = setup();
    http.expectOne((r) => r.url === '/api/v1/reports/summary').flush({ message: 'A report can cover at most one year' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')).not.toBeNull();
  });
});

describe('Notification bell', () => {
  const NOTE = { id: 'n1', kind: 'LAB_ORDER', title: 'New lab order: HB', link: '/laboratory', createdAt: '2026-12-04T08:00:00Z', read: false };

  function setup() {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Shell);
    fixture.detectChanges();
    http.expectOne('/api/v1/notifications').flush({ items: [NOTE], unread: 1 });
    fixture.detectChanges();
    return { fixture, http, el: fixture.nativeElement as HTMLElement };
  }

  const bell = (el: HTMLElement) => el.querySelector('.bell > button') as HTMLButtonElement;

  it('shows the real unread count on the bell', () => {
    const { el } = setup();
    expect(bell(el).getAttribute('aria-label')).toBe('Notifications, 1 unread');
    expect(el.querySelector('.dot')?.textContent?.trim()).toBe('1');
  });

  it('opens the list, marks one read and goes to its page', () => {
    const { fixture, http, el } = setup();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    bell(el).click();
    fixture.detectChanges();
    expect(el.querySelector('.panel')?.textContent).toContain('New lab order: HB');
    (el.querySelector('.panel li button') as HTMLButtonElement).click();
    http.expectOne('/api/v1/notifications/n1/read').flush(null);
    http.expectOne('/api/v1/notifications').flush({ items: [{ ...NOTE, read: true }], unread: 0 });
    expect(navigate).toHaveBeenCalledWith('/laboratory');
    fixture.detectChanges();
    expect(el.querySelector('.dot')).toBeNull();
  });

  it('marks everything read', () => {
    const { fixture, http, el } = setup();
    bell(el).click();
    fixture.detectChanges();
    ([...el.querySelectorAll('.panel button.link')][0] as HTMLButtonElement).click();
    http.expectOne('/api/v1/notifications/read-all').flush(null);
    http.expectOne('/api/v1/notifications').flush({ items: [{ ...NOTE, read: true }], unread: 0 });
    expect(TestBed.inject(NotificationService).unread()).toBe(0);
  });

  it('says so when there is nothing', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Shell);
    fixture.detectChanges();
    http.expectOne('/api/v1/notifications').flush({ items: [], unread: 0 });
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    bell(el).click();
    fixture.detectChanges();
    expect(el.querySelector('.panel')?.textContent).toContain('You have no notifications');
  });
});
