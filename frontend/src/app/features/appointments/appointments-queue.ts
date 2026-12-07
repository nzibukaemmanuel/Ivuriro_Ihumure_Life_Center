import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Loading } from '../../shared/ui/loading';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { addDays, clinicDate, clinicTime, isDateString, longDate, todayInClinic } from '../../core/clinic-time';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { PillTone, StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { Appointment, AppointmentStatus, Provider, Queue } from './appointment.models';
import { AppointmentService } from './appointment.service';

const LABELS: Record<AppointmentStatus, string> = {
  SCHEDULED: 'Expected', CHECKED_IN: 'Waiting', COMPLETED: 'Done', NO_SHOW: 'No-show', CANCELLED: 'Cancelled',
};
const TONES: Record<AppointmentStatus, PillTone> = {
  SCHEDULED: 'blue', CHECKED_IN: 'orange', COMPLETED: 'green', NO_SHOW: 'gray', CANCELLED: 'gray',
};
const STATUS_ORDER: readonly AppointmentStatus[] = ['CHECKED_IN', 'SCHEDULED', 'COMPLETED', 'NO_SHOW', 'CANCELLED'];

/** One clinic day for the front desk: who is waiting, who is expected, and what has happened. */
@Component({
  selector: 'app-appointments-queue',
  imports: [Loading, ListFilter, ReactiveFormsModule, RouterLink, StatusPill, RowMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './appointments-queue.html',
  styleUrls: ['../patients/patients.scss', './appointments.scss', './appointments-queue.scss'],
})
export class AppointmentsQueue {
  private readonly appointments = inject(AppointmentService);
  protected readonly auth = inject(AuthService);

  /** Optional `?date=yyyy-MM-dd`, so a booking can send the user to the day it just filled. */
  /** A doctor to show, from a link such as the header search. */
  readonly provider = input<string>();
  readonly date = input<string>();

  private readonly picked = signal<string | null>(null);
  protected readonly day = computed(() => this.picked() ?? (isDateString(this.date()) ? this.date()! : todayInClinic()));
  protected readonly providerId = signal<string>('');
  protected readonly search = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly statusFilter = signal<AppointmentStatus | null>(null);

  protected readonly providers = signal<Provider[]>([]);
  protected readonly queue = signal<Queue | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  /** The moment the list was loaded: "has it started" and "is it today" are judged against it. */
  protected readonly loadedAt = signal(Date.now());

  protected readonly cancelling = signal<string | null>(null);
  protected readonly working = signal<string | null>(null);
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] });

  protected readonly statuses = STATUS_ORDER;
  protected readonly isToday = computed(() => this.day() === todayInClinic(new Date(this.loadedAt())));
  protected readonly heading = computed(() => longDate(this.day()));
  protected readonly visible = computed(() => {
    const q = this.queue();
    const filter = this.statusFilter();
    return q ? filterRows(q.entries.filter((e) => !filter || e.status === filter), this.search(), (e) => `${e.patient.fullName} ${e.patient.patientNumber} ${e.provider.fullName} ${e.reason ?? ''}`) : [];
  });

  constructor() {
    effect(() => {
      const p = this.provider();
      if (p) untracked(() => this.providerId.set(p));
    });
    this.appointments.providers().subscribe({
      next: (list) => this.providers.set(list),
      error: () => this.providers.set([]), // the filter is a convenience; the queue still works without it
    });
    effect(() => {
      this.day();
      this.providerId();
      untracked(() => this.load());
    });
  }

  protected load(keepMessage = false): void {
    this.loading.set(true);
    if (!keepMessage) {
      this.error.set(null);
    }
    this.appointments.queue({ date: this.day(), providerId: this.providerId() || null }).subscribe({
      next: (q) => {
        this.queue.set(q);
        this.loadedAt.set(Date.now());
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the appointments.'));
      },
    });
  }

  protected shift(days: number): void {
    this.picked.set(addDays(this.day(), days));
  }

  protected setDay(value: string): void {
    if (isDateString(value)) {
      this.picked.set(value);
    }
  }

  protected setProvider(value: string): void {
    this.providerId.set(value);
  }

  protected toggleStatus(s: AppointmentStatus): void {
    this.statusFilter.update((current) => (current === s ? null : s));
  }

  protected label(s: AppointmentStatus): string {
    return LABELS[s];
  }

  protected tone(s: AppointmentStatus): PillTone {
    return TONES[s];
  }

  protected time(iso: string): string {
    return clinicTime(iso);
  }

  protected started(a: Appointment): boolean {
    return Date.parse(a.startsAt) <= this.loadedAt();
  }

  protected forToday(a: Appointment): boolean {
    return clinicDate(a.startsAt) === todayInClinic(new Date(this.loadedAt()));
  }

  protected canCheckIn(a: Appointment): boolean {
    return a.status === 'SCHEDULED' && this.forToday(a) && this.auth.hasPermission('APPOINTMENT_CHECKIN');
  }

  protected canNoShow(a: Appointment): boolean {
    return a.status === 'SCHEDULED' && this.started(a) && this.auth.hasPermission('APPOINTMENT_CHECKIN');
  }

  protected canMove(a: Appointment): boolean {
    return a.status === 'SCHEDULED' && !this.started(a) && this.auth.hasPermission('APPOINTMENT_WRITE');
  }

  protected canCancel(a: Appointment): boolean {
    return a.status === 'SCHEDULED' && this.auth.hasPermission('APPOINTMENT_WRITE');
  }

  protected menu(a: Appointment): RowMenuItem[] {
    const busy = this.working() === a.id;
    const items: RowMenuItem[] = [];
    if (this.auth.hasPermission('PATIENT_READ')) items.push({ label: 'Open patient', link: ['/patients', a.patient.id] });
    if (this.canCheckIn(a)) items.push({ label: 'Check in', action: () => this.checkIn(a), disabled: busy });
    if (this.canNoShow(a)) items.push({ label: 'Mark no-show', action: () => this.noShow(a), disabled: busy });
    if (this.canMove(a)) items.push({ label: 'Reschedule', link: ['/appointments', a.id, 'reschedule'] });
    if (this.canCancel(a)) items.push({ label: 'Cancel appointment', action: () => this.startCancel(a), danger: true, disabled: busy });
    return items;
  }

  protected checkIn(a: Appointment): void {
    this.act(a, this.appointments.checkIn(a.id, a.version), `${a.patient.fullName} is checked in.`);
  }

  protected noShow(a: Appointment): void {
    this.act(a, this.appointments.noShow(a.id, a.version), `${a.patient.fullName} is marked as a no-show.`);
  }

  protected startCancel(a: Appointment): void {
    this.reason.reset('');
    this.cancelling.set(a.id);
  }

  protected confirmCancel(a: Appointment): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.act(a, this.appointments.cancel(a.id, a.version, this.reason.value.trim()), `The appointment for ${a.patient.fullName} is cancelled.`);
  }

  private act(a: Appointment, call: Observable<Appointment>, success: string): void {
    this.working.set(a.id);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: () => {
        this.working.set(null);
        this.cancelling.set(null);
        this.notice.set(success);
        this.load();
      },
      error: (e: unknown) => {
        this.working.set(null);
        this.error.set(describeError(e));
        this.load(true); // the list on screen is probably out of date: show what is true now, keep the explanation
      },
    });
  }
  /** Saves the day's rows now on screen (after any search or status) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('appointments-' + this.day()), ['Time', 'Patient number', 'Patient', 'Doctor', 'Status', 'Reason'],
      this.visible().map((a) => [stamp(a.startsAt), a.patient.patientNumber, a.patient.fullName, a.provider.fullName, LABELS[a.status], a.reason]));
  }
}
