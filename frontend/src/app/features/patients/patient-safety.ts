import { ChangeDetectionStrategy, Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { StatusPill, PillTone } from '../../shared/ui/status-pill';
import { Alert, AlertCategory, Allergy, AllergyStatus, Severity } from './patient.models';
import { PatientService, describeError } from './patient.service';

const SEVERITY_TONE: Record<Severity, PillTone> = { MILD: 'gray', MODERATE: 'blue', SEVERE: 'orange', LIFE_THREATENING: 'orange' };

/** Allergies and alerts on one patient. Anyone who can read the patient sees them; clinicians can change them. */
@Component({
  selector: 'app-patient-safety',
  imports: [ReactiveFormsModule, StatusPill],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-safety.html',
  styleUrls: ['./patients.scss', './patient-safety.scss'],
})
export class PatientSafety implements OnInit {
  private readonly patients = inject(PatientService);
  private readonly fb = inject(FormBuilder).nonNullable;

  readonly patientId = input.required<string>();
  /** The patient can only be changed while active, and only by clinicians (ALLERGY_WRITE). */
  readonly canWrite = input(false);
  /** Tells the page what to show in its warning banner. */
  readonly loaded = output<{ allergies: Allergy[]; alerts: Alert[] }>();

  protected readonly allergies = signal<Allergy[]>([]);
  protected readonly alerts = signal<Alert[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly severities: Severity[] = ['MILD', 'MODERATE', 'SEVERE', 'LIFE_THREATENING'];
  protected readonly categories: AlertCategory[] = ['CLINICAL', 'SAFETY', 'ADMINISTRATIVE'];

  protected readonly allergyForm = this.fb.group({
    substance: ['', [Validators.required, Validators.maxLength(120)]],
    reaction: [''],
    severity: ['MODERATE' as Severity],
  });
  protected readonly alertForm = this.fb.group({
    category: ['SAFETY' as AlertCategory],
    message: ['', [Validators.required, Validators.maxLength(300)]],
  });

  ngOnInit(): void {
    this.reload();
  }

  protected tone(s: Severity): PillTone {
    return SEVERITY_TONE[s];
  }

  protected label(s: string): string {
    return s.charAt(0) + s.slice(1).toLowerCase().replaceAll('_', ' ');
  }

  protected addAllergy(): void {
    if (this.allergyForm.invalid) {
      this.allergyForm.markAllAsTouched();
      return;
    }
    const v = this.allergyForm.getRawValue();
    this.run(this.patients.addAllergy(this.patientId(), {
      substance: v.substance.trim(), reaction: v.reaction.trim() || null, severity: v.severity,
    }), () => this.allergyForm.reset({ substance: '', reaction: '', severity: 'MODERATE' }));
  }

  protected setAllergyStatus(a: Allergy, status: AllergyStatus): void {
    this.run(this.patients.updateAllergy(this.patientId(), a, status));
  }

  protected addAlert(): void {
    if (this.alertForm.invalid) {
      this.alertForm.markAllAsTouched();
      return;
    }
    const v = this.alertForm.getRawValue();
    this.run(this.patients.addAlert(this.patientId(), { category: v.category, message: v.message.trim() }),
      () => this.alertForm.reset({ category: 'SAFETY', message: '' }));
  }

  protected setAlertActive(a: Alert, active: boolean): void {
    this.run(this.patients.setAlertActive(this.patientId(), a, active));
  }

  private run(call: import('rxjs').Observable<unknown>, after?: () => void): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: () => {
        after?.();
        this.busy.set(false);
        this.reload();
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(describeError(e));
        this.reload(); // a stale version means someone else changed it: show their version
      },
    });
  }

  private reload(): void {
    const id = this.patientId();
    this.patients.allergies(id).subscribe({
      next: (a) => {
        this.allergies.set(a);
        this.emit();
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load allergies.')),
    });
    this.patients.alerts(id).subscribe({
      next: (a) => {
        this.alerts.set(a);
        this.emit();
      },
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load alerts.')),
    });
  }

  private emit(): void {
    this.loaded.emit({ allergies: this.allergies(), alerts: this.alerts() });
  }
}
