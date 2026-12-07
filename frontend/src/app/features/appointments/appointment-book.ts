import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Loading } from '../../shared/ui/loading';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { addDays, clinicDate, clinicTime, isDateString, shortDate, todayInClinic } from '../../core/clinic-time';
import { PatientSummary } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { Appointment, DayAvailability, Provider, Slot } from './appointment.models';
import { AppointmentService } from './appointment.service';
import { PatientPicker } from './patient-picker';

const WINDOW_DAYS = 7;

/**
 * Books a new appointment (`/appointments/new`) or moves an existing one (`/appointments/:id/reschedule`).
 * Only slots the server reports as free are offered; if someone else takes one first the server says so and the
 * slots are reloaded.
 */
@Component({
  selector: 'app-appointment-book',
  imports: [Loading, ReactiveFormsModule, RouterLink, PatientPicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './appointment-book.html',
  styleUrls: ['../patients/patients.scss', './appointments.scss', './appointment-book.scss'],
})
export class AppointmentBook {
  private readonly appointments = inject(AppointmentService);
  private readonly router = inject(Router);

  /** Present on `/appointments/:id/reschedule`. */
  readonly id = input<string>();

  protected readonly existing = signal<Appointment | null>(null);
  protected readonly rescheduling = computed(() => this.id() !== undefined);

  protected readonly providers = signal<Provider[]>([]);
  protected readonly patient = signal<PatientSummary | null>(null);
  protected readonly providerId = signal('');
  protected readonly from = signal(todayInClinic());
  protected readonly days = signal<DayAvailability[]>([]);
  protected readonly chosenDay = signal<string | null>(null);
  protected readonly slot = signal<Slot | null>(null);

  protected readonly loadingSlots = signal(false);
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(300)] });

  protected readonly today = todayInClinic();
  protected readonly visibleSlots = computed(() => this.days().find((d) => d.date === this.chosenDay())?.slots ?? []);
  protected readonly noSlotsAtAll = computed(() => this.days().length > 0 && this.days().every((d) => d.slots.length === 0));
  protected readonly canSave = computed(
    () => !this.saving() && this.slot() !== null && this.providerId() !== '' && (this.rescheduling() || this.patient() !== null),
  );

  constructor() {
    this.appointments.providers().subscribe({
      next: (list) => this.providers.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the doctors.')),
    });
    effect(() => {
      const id = this.id();
      if (id) {
        untracked(() => this.loadExisting(id));
      }
    });
    effect(() => {
      this.providerId();
      this.from();
      untracked(() => this.loadSlots());
    });
  }

  private loadExisting(id: string): void {
    this.appointments.get(id).subscribe({
      next: (a) => {
        this.existing.set(a);
        this.providerId.set(a.provider.id);
        this.from.set(clinicDate(a.startsAt) < todayInClinic() ? todayInClinic() : clinicDate(a.startsAt));
        this.reason.setValue(a.reason ?? '');
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the appointment.')),
    });
  }

  protected loadSlots(): void {
    this.slot.set(null);
    if (!this.providerId()) {
      this.days.set([]);
      this.chosenDay.set(null);
      return;
    }
    this.loadingSlots.set(true);
    const from = this.from();
    this.appointments.availability(this.providerId(), from, addDays(from, WINDOW_DAYS - 1)).subscribe({
      next: (a) => {
        this.days.set(a.days);
        const keep = this.chosenDay();
        const stillThere = a.days.find((d) => d.date === keep && d.slots.length > 0);
        this.chosenDay.set(stillThere ? stillThere.date : (a.days.find((d) => d.slots.length > 0)?.date ?? a.days[0]?.date ?? null));
        this.loadingSlots.set(false);
      },
      error: (e: unknown) => {
        this.days.set([]);
        this.loadingSlots.set(false);
        this.error.set(describeError(e, 'Could not load the free times.'));
      },
    });
  }

  protected pickPatient(p: PatientSummary): void {
    this.patient.set(p);
  }

  protected clearPatient(): void {
    this.patient.set(null);
  }

  protected setProvider(value: string): void {
    this.providerId.set(value);
  }

  protected setFrom(value: string): void {
    if (isDateString(value) && value >= this.today) {
      this.from.set(value);
    }
  }

  protected shiftWindow(dir: -1 | 1): void {
    const next = addDays(this.from(), dir * WINDOW_DAYS);
    this.from.set(next < this.today ? this.today : next);
  }

  protected chooseDay(d: DayAvailability): void {
    this.chosenDay.set(d.date);
    this.slot.set(null);
  }

  protected choose(s: Slot): void {
    this.slot.set(s);
  }

  protected dayLabel(date: string): string {
    return shortDate(date);
  }

  protected clinicDay(iso: string): string {
    return clinicDate(iso);
  }

  protected time(iso: string): string {
    return clinicTime(iso);
  }

  protected save(): void {
    const slot = this.slot();
    if (!slot || !this.canSave() || this.reason.invalid) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    const reason = this.reason.value.trim() || null;
    const existing = this.existing();
    const call = existing
      ? this.appointments.reschedule(existing.id, existing.version, this.providerId() === existing.provider.id ? null : this.providerId(), slot.start)
      : this.appointments.book({ patientId: this.patient()!.id, providerId: this.providerId(), startsAt: slot.start, reason });
    call.subscribe({
      next: (a) => {
        this.saving.set(false);
        void this.router.navigate(['/appointments'], { queryParams: { date: clinicDate(a.startsAt) } });
      },
      error: (e: unknown) => {
        this.saving.set(false);
        this.error.set(describeError(e));
        this.loadSlots(); // the chosen time may be gone: show what is free now
      },
    });
  }
}
