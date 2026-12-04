import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { AuthService } from '../../core/auth/auth.service';
import { clinicDate, clinicInstantFromInput, clinicTime, shortDate } from '../../core/clinic-time';
import { describeError } from '../patients/patient.service';
import { Provider, Schedule, TimeOff, WEEKDAYS, Weekday, WorkingBlock } from './appointment.models';
import { AppointmentService } from './appointment.service';

const DAY_NAMES: Record<Weekday, string> = {
  MONDAY: 'Monday', TUESDAY: 'Tuesday', WEDNESDAY: 'Wednesday', THURSDAY: 'Thursday', FRIDAY: 'Friday', SATURDAY: 'Saturday', SUNDAY: 'Sunday',
};

type BlockGroup = FormGroup<{
  day: FormControl<Weekday>;
  start: FormControl<string>;
  end: FormControl<string>;
  slotMinutes: FormControl<number>;
}>;

/** Doctors' weekly hours and time off. Everyone with SCHEDULE_READ sees it; SCHEDULE_WRITE can change it. */
@Component({
  selector: 'app-schedules',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './schedules.html',
  styleUrls: ['../patients/patients.scss', './appointments.scss', './schedules.scss'],
})
export class Schedules {
  private readonly appointments = inject(AppointmentService);
  protected readonly auth = inject(AuthService);

  protected readonly providers = signal<Provider[]>([]);
  protected readonly providerId = signal('');
  protected readonly schedule = signal<Schedule | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly warning = signal<string | null>(null);
  protected readonly saving = signal(false);
  /** Server messages keyed by block index, shown under the row they belong to. */
  protected readonly rowErrors = signal<Record<number, string>>({});

  protected readonly canEdit = computed(() => this.auth.hasPermission('SCHEDULE_WRITE'));
  protected readonly weekdays = WEEKDAYS;
  protected readonly blocks = new FormArray<BlockGroup>([]);
  protected readonly off = new FormGroup({
    startsAt: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    endsAt: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    reason: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(200)] }),
  });

  constructor() {
    this.appointments.providers().subscribe({
      next: (list) => {
        this.providers.set(list);
        if (list.length > 0 && !this.providerId()) {
          this.providerId.set(list[0].id);
        }
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the doctors.')),
    });
    effect(() => {
      const id = this.providerId();
      if (id) {
        untracked(() => this.load(id));
      }
    });
  }

  protected setProvider(value: string): void {
    this.notice.set(null);
    this.warning.set(null);
    this.providerId.set(value);
  }

  protected dayName(d: Weekday): string {
    return DAY_NAMES[d];
  }

  private load(id: string): void {
    this.loading.set(true);
    this.error.set(null);
    this.appointments.schedule(id).subscribe({
      next: (s) => {
        this.show(s);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.schedule.set(null);
        this.error.set(describeError(e, 'Could not load the schedule.'));
      },
    });
  }

  private show(s: Schedule): void {
    this.schedule.set(s);
    this.rowErrors.set({});
    this.blocks.clear();
    s.workingHours.forEach((b) => this.blocks.push(this.row(b)));
  }

  private row(b: WorkingBlock): BlockGroup {
    return new FormGroup({
      day: new FormControl<Weekday>(b.day, { nonNullable: true }),
      start: new FormControl(b.start, { nonNullable: true, validators: [Validators.required] }),
      end: new FormControl(b.end, { nonNullable: true, validators: [Validators.required] }),
      slotMinutes: new FormControl(b.slotMinutes, { nonNullable: true, validators: [Validators.required, Validators.min(5), Validators.max(120)] }),
    });
  }

  protected addBlock(): void {
    this.blocks.push(this.row({ day: 'MONDAY', start: '08:00', end: '12:00', slotMinutes: 30 }));
  }

  protected removeBlock(i: number): void {
    this.blocks.removeAt(i);
    this.rowErrors.set({});
  }

  protected saveHours(): void {
    if (this.blocks.invalid) {
      this.blocks.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.rowErrors.set({});
    const payload: WorkingBlock[] = this.blocks.getRawValue();
    this.appointments.replaceWorkingHours(this.providerId(), payload).subscribe({
      next: (s) => {
        this.saving.set(false);
        this.show(s);
        this.notice.set('Working hours saved.');
      },
      error: (e: unknown) => {
        this.saving.set(false);
        const byRow = this.violationsByRow(e);
        if (Object.keys(byRow).length > 0) {
          this.rowErrors.set(byRow);
          this.error.set('Some rows need attention.');
        } else {
          this.error.set(describeError(e));
        }
      },
    });
  }

  /** The server names offending fields like `blocks[2].end`; turn them into per-row messages. */
  private violationsByRow(e: unknown): Record<number, string> {
    const out: Record<number, string> = {};
    const list = (e as { error?: { violations?: { field?: string; message?: string }[] } })?.error?.violations ?? [];
    for (const v of list) {
      const m = /^blocks\[(\d+)]/.exec(v.field ?? '');
      if (m) {
        out[Number(m[1])] = v.message ?? 'Please check this row.';
      }
    }
    return out;
  }

  protected addTimeOff(): void {
    if (this.off.invalid) {
      this.off.markAllAsTouched();
      return;
    }
    const v = this.off.getRawValue();
    this.saving.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.warning.set(null);
    this.appointments
      .addTimeOff(this.providerId(), {
        startsAt: clinicInstantFromInput(v.startsAt),
        endsAt: clinicInstantFromInput(v.endsAt),
        reason: v.reason.trim() || null,
      })
      .subscribe({
        next: (t) => {
          this.saving.set(false);
          this.off.reset({ startsAt: '', endsAt: '', reason: '' });
          this.notice.set('Time off added.');
          const n = t.affectedAppointments ?? 0;
          if (n > 0) {
            this.warning.set(`${n} booked appointment${n === 1 ? ' falls' : 's fall'} inside this period. They have not been changed: contact those patients and reschedule or cancel them.`);
          }
          this.load(this.providerId());
        },
        error: (e: unknown) => {
          this.saving.set(false);
          this.error.set(describeError(e));
        },
      });
  }

  protected removeTimeOff(t: TimeOff): void {
    this.error.set(null);
    this.notice.set(null);
    this.warning.set(null);
    this.appointments.removeTimeOff(this.providerId(), t.id).subscribe({
      next: () => {
        this.notice.set('Time off removed.');
        this.load(this.providerId());
      },
      error: (e: unknown) => this.error.set(describeError(e)),
    });
  }

  protected period(t: TimeOff): string {
    const a = clinicDate(t.startsAt);
    const b = clinicDate(t.endsAt);
    return a === b
      ? `${shortDate(a)}, ${clinicTime(t.startsAt)}–${clinicTime(t.endsAt)}`
      : `${shortDate(a)} ${clinicTime(t.startsAt)} → ${shortDate(b)} ${clinicTime(t.endsAt)}`;
  }

  protected readonly hasHours = computed(() => (this.schedule()?.workingHours.length ?? 0) > 0);
}
