import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { Avatar } from '../../shared/ui/avatar';
import { StatusPill } from '../../shared/ui/status-pill';
import { PatientTimeline } from '../clinical/patient-timeline';
import { PatientConsent } from './patient-consent';
import { PatientSafety } from './patient-safety';
import { Alert, Allergy, Patient } from './patient.models';
import { PatientService, describeError } from './patient.service';

const AGE_OF_MAJORITY = 18;

/** One patient: warnings first, then details, allergies and alerts, and consent. */
@Component({
  selector: 'app-patient-detail',
  imports: [Loading, RouterLink, ReactiveFormsModule, DatePipe, Avatar, StatusPill, PatientSafety, PatientConsent, PatientTimeline],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-detail.html',
  styleUrls: ['./patients.scss', './patient-detail.scss'],
})
export class PatientDetail implements OnInit {
  private readonly patients = inject(PatientService);
  protected readonly auth = inject(AuthService);

  /** Bound from the route (`:id`). */
  readonly id = input.required<string>();

  protected readonly patient = signal<Patient | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly archiving = signal(false);
  protected readonly reason = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] });
  private readonly flags = signal<{ allergies: Allergy[]; alerts: Alert[] }>({ allergies: [], alerts: [] });

  protected readonly active = computed(() => this.patient()?.status === 'ACTIVE');
  protected readonly isMinor = computed(() => (this.patient()?.ageYears ?? AGE_OF_MAJORITY) < AGE_OF_MAJORITY);

  /** What staff must not miss: severe allergies and active alerts, in plain sentences. */
  protected readonly warnings = computed(() => {
    const { allergies, alerts } = this.flags();
    const severe = allergies
      .filter((a) => a.status === 'ACTIVE' && (a.severity === 'SEVERE' || a.severity === 'LIFE_THREATENING'))
      .map((a) => `Allergy: ${a.substance} (${a.severity === 'LIFE_THREATENING' ? 'life-threatening' : 'severe'})`);
    return [...severe, ...alerts.filter((a) => a.active).map((a) => a.message)];
  });

  ngOnInit(): void {
    this.load();
  }

  protected setFlags(f: { allergies: Allergy[]; alerts: Alert[] }): void {
    this.flags.set(f);
  }

  protected name(p: Patient): string {
    return [p.firstName, p.otherNames, p.lastName].filter(Boolean).join(' ');
  }

  protected archive(): void {
    if (this.reason.invalid) {
      this.reason.markAsTouched();
      return;
    }
    this.run(this.patients.archive(this.id(), this.reason.value.trim()), () => {
      this.archiving.set(false);
      this.reason.reset('');
    });
  }

  protected restore(): void {
    this.run(this.patients.restore(this.id()));
  }

  private run(call: import('rxjs').Observable<Patient>, after?: () => void): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (p) => {
        this.patient.set(p);
        after?.();
        this.busy.set(false);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(describeError(e));
      },
    });
  }

  private load(): void {
    this.patients.get(this.id()).subscribe({
      next: (p) => this.patient.set(p),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load the patient.')),
    });
  }
}
