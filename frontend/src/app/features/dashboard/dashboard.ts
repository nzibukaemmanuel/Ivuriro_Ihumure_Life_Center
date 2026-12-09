import { HttpClient, HttpParams } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { clinicTime, todayInClinic } from '../../core/clinic-time';
import { NotificationService } from '../../core/notifications/notification.service';
import { Avatar } from '../../shared/ui/avatar';
import { StatusPill } from '../../shared/ui/status-pill';
import { Appointment, AppointmentStatus, Provider, Queue } from '../appointments/appointment.models';
import { ugx } from '../billing/billing.models';
import { Visit } from '../clinical/clinical.models';
import { Page } from '../patients/patient.models';
import { PatientSummary } from '../patients/patient.models';
import { Report } from '../reports/reports.models';
import { APPOINTMENT_LABELS, APPOINTMENT_TONES, QUICK_ACTIONS } from './dashboard.data';
import { StatCardModel } from './dashboard.models';

const STATUS_ORDER: AppointmentStatus[] = ['SCHEDULED', 'CHECKED_IN', 'COMPLETED', 'CANCELLED', 'NO_SHOW'];

/**
 * The home screen. Every block loads from the real API and appears only for people who may see that data,
 * so a nurse never sees money and an accountant never sees the clinic queue.
 */
@Component({
  selector: 'app-dashboard',
  imports: [DatePipe, RouterLink, Avatar, StatusPill],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './dashboard.html',
  styleUrls: ['./dashboard.scss', './dashboard-extra.scss'],
})
export class Dashboard implements OnInit {
  private readonly http = inject(HttpClient);
  protected readonly auth = inject(AuthService);
  protected readonly notifications = inject(NotificationService);

  protected readonly today = new Date();
  protected readonly welcomeName = computed(() => this.auth.user()?.fullName ?? '');

  protected readonly queue = signal<Queue | null>(null);
  protected readonly patientPage = signal<Page<PatientSummary> | null>(null);
  protected readonly providers = signal<Provider[] | null>(null);
  protected readonly visits = signal<Visit[] | null>(null);
  protected readonly report = signal<Report | null>(null);
  protected readonly failed = signal<string[]>([]);

  protected readonly can = (p: string) => this.auth.hasPermission(p);
  protected readonly ugx = ugx;
  protected readonly clinicTime = clinicTime;
  protected readonly statusLabel = (s: AppointmentStatus) => APPOINTMENT_LABELS[s];
  protected readonly statusTone = (s: AppointmentStatus) => APPOINTMENT_TONES[s];

  protected readonly quickActions = computed(() => QUICK_ACTIONS.filter((q) => this.auth.hasPermission(q.permission)));
  protected readonly appointments = computed<Appointment[]>(() =>
    [...(this.queue()?.entries ?? [])].sort((a, b) => a.startsAt.localeCompare(b.startsAt)));
  protected readonly counts = computed(() => {
    const c = this.queue()?.counts;
    return STATUS_ORDER.map((s) => ({ status: s, label: APPOINTMENT_LABELS[s], value: c?.[s] ?? 0 }));
  });
  protected readonly recentPatients = computed(() => this.patientPage()?.content ?? []);
  protected readonly activity = computed(() => this.notifications.items().slice(0, 6));

  /** Appointments per doctor today, so the doctor list shows who is busy. */
  protected readonly perDoctor = computed(() => {
    const map = new Map<string, number>();
    for (const a of this.queue()?.entries ?? []) {
      if (a.status !== 'CANCELLED' && a.status !== 'NO_SHOW') {
        map.set(a.provider.id, (map.get(a.provider.id) ?? 0) + 1);
      }
    }
    return map;
  });

  /** Headline cards: only the ones this person may see. */
  protected readonly stats = computed<StatCardModel[]>(() => {
    const cards: StatCardModel[] = [];
    const patients = this.patientPage();
    if (this.can('PATIENT_READ')) {
      cards.push({ label: 'Patients', value: patients ? String(patients.totalElements) : '…', hint: 'Active records', icon: 'group', color: 'var(--tone-blue)', soft: 'var(--tone-blue-soft)', link: '/patients' });
    }
    if (this.can('APPOINTMENT_READ')) {
      const q = this.queue();
      const open = q ? q.entries.filter((a) => a.status !== 'CANCELLED' && a.status !== 'NO_SHOW').length : null;
      cards.push({ label: 'Appointments today', value: open === null ? '…' : String(open), hint: q ? `${q.counts.COMPLETED ?? 0} completed` : '', icon: 'calendar_month', color: 'var(--tone-green)', soft: 'var(--tone-green-soft)', link: '/appointments' });
    }
    if (this.can('CLINICAL_READ')) {
      const v = this.visits();
      const waiting = v ? v.filter((x) => x.status !== 'COMPLETED').length : null;
      cards.push({ label: 'In the clinic now', value: waiting === null ? '…' : String(waiting), hint: 'Visits not yet finished', icon: 'stethoscope', color: 'var(--tone-sky)', soft: 'var(--tone-sky-soft)', link: '/visits' });
    }
    if (this.can('SCHEDULE_READ')) {
      const p = this.providers();
      cards.push({ label: 'Doctors', value: p ? String(p.length) : '…', hint: 'On the schedule', icon: 'person', color: 'var(--tone-violet)', soft: 'var(--tone-violet-soft)', link: '/doctors' });
    }
    const r = this.report();
    if (this.can('REPORT_READ')) {
      cards.push({ label: 'Owed to the clinic', value: r ? ugx(r.money.outstandingUgx) : '…', hint: 'Unpaid balances right now', icon: 'paid', color: 'var(--tone-amber)', soft: 'var(--tone-amber-soft)', link: '/billing' });
    }
    if (cards.length < 4) {
      cards.push({ label: 'Unread notifications', value: String(this.notifications.unread()), hint: 'Waiting for you', icon: 'notifications', color: 'var(--tone-amber)', soft: 'var(--tone-amber-soft)', link: '/dashboard' });
    }
    return cards.slice(0, 4);
  });

  ngOnInit(): void {
    const date = todayInClinic();
    if (this.can('APPOINTMENT_READ')) {
      this.load('appointments', this.http.get<Queue>('/api/v1/appointments', { params: new HttpParams().set('date', date) }), (q) => this.queue.set(q));
    }
    if (this.can('PATIENT_READ')) {
      this.load('patients', this.http.get<Page<PatientSummary>>('/api/v1/patients', {
        params: new HttpParams().set('status', 'ACTIVE').set('page', 0).set('size', 5),
      }), (p) => this.patientPage.set(p));
    }
    if (this.can('SCHEDULE_READ')) {
      this.load('doctors', this.http.get<Provider[]>('/api/v1/providers'), (p) => this.providers.set(p));
    }
    if (this.can('CLINICAL_READ')) {
      this.load('the clinic queue', this.http.get<Visit[]>('/api/v1/visits'), (v) => this.visits.set(v));
    }
    if (this.can('REPORT_READ')) {
      const first = date.slice(0, 8) + '01';
      this.load('the report', this.http.get<Report>('/api/v1/reports/summary', { params: new HttpParams().set('from', first).set('to', date) }), (r) => this.report.set(r));
    }
    this.notifications.refresh();
  }

  private load<T>(what: string, call: import('rxjs').Observable<T>, done: (value: T) => void): void {
    call.subscribe({ next: done, error: () => this.failed.update((f) => [...f, what]) });
  }
}
