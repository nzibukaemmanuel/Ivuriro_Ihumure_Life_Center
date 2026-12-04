import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { clinicDate } from '../../core/clinic-time';
import { PatientSummary } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { Provider } from './appointment.models';
import { AppointmentService } from './appointment.service';
import { PatientPicker } from './patient-picker';

/** Adds a patient who has just walked in: the server takes the doctor's next free slot today and checks them in. */
@Component({
  selector: 'app-walk-in',
  imports: [ReactiveFormsModule, RouterLink, PatientPicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './walk-in.html',
  styleUrls: ['../patients/patients.scss', './appointments.scss', './appointment-book.scss'],
})
export class WalkIn {
  private readonly appointments = inject(AppointmentService);
  private readonly router = inject(Router);

  protected readonly providers = signal<Provider[]>([]);
  protected readonly patient = signal<PatientSummary | null>(null);
  protected readonly providerId = signal('');
  protected readonly saving = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.maxLength(300)] });
  protected readonly canSave = computed(() => !this.saving() && this.patient() !== null && this.providerId() !== '');

  constructor() {
    this.appointments.providers().subscribe({
      next: (list) => this.providers.set(list),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the doctors.')),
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

  protected save(): void {
    if (!this.canSave() || this.reason.invalid) {
      return;
    }
    this.saving.set(true);
    this.error.set(null);
    this.appointments
      .walkIn({ patientId: this.patient()!.id, providerId: this.providerId(), reason: this.reason.value.trim() || null })
      .subscribe({
        next: (a) => {
          this.saving.set(false);
          void this.router.navigate(['/appointments'], { queryParams: { date: clinicDate(a.startsAt) } });
        },
        error: (e: unknown) => {
          this.saving.set(false);
          this.error.set(describeError(e));
        },
      });
  }
}
