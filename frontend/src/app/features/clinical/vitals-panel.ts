import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, ValidatorFn, Validators } from '@angular/forms';
import { StatusPill } from '../../shared/ui/status-pill';
import { describeError } from '../patients/patient.service';
import { Assessment, AssessmentInput, PRIORITY_LABELS, Priority, Visit } from './clinical.models';
import { ClinicalService } from './clinical.service';

const range = (min: number, max: number): ValidatorFn[] => [Validators.min(min), Validators.max(max)];
const num = (min: number, max: number) => new FormControl<number | null>(null, range(min, max));

/** Vitals and triage for one visit. Nurses add readings; every reading stays in the history, so a correction is a new one. */
@Component({
  selector: 'app-vitals-panel',
  imports: [ReactiveFormsModule, DatePipe, StatusPill],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './vitals-panel.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './clinical.scss'],
})
export class VitalsPanel {
  private readonly clinical = inject(ClinicalService);

  readonly visit = input.required<Visit>();
  readonly canWrite = input(false);
  /** Sent after a reading is saved, with the refreshed visit. */
  readonly saved = output<Visit>();

  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly editable = computed(() => this.canWrite() && this.visit().status !== 'COMPLETED');
  protected readonly priorities = (Object.keys(PRIORITY_LABELS) as Priority[]).map((value) => ({ value, label: PRIORITY_LABELS[value] }));
  protected readonly priorityLabel = (p: Priority) => PRIORITY_LABELS[p];

  protected readonly form = new FormGroup({
    temperatureC: num(30, 45),
    pulseBpm: num(20, 250),
    systolicMmhg: num(50, 300),
    diastolicMmhg: num(20, 200),
    respiratoryRate: num(4, 80),
    oxygenPercent: num(50, 100),
    weightKg: num(0.3, 400),
    heightCm: num(20, 250),
    painScore: num(0, 10),
    chiefComplaint: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(300)] }),
    priority: new FormControl<Priority>('ROUTINE', { nonNullable: true }),
    note: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(500)] }),
  });

  constructor() {
    // Start the form from the visit's complaint (the reason given at the desk) the first time it is shown.
    effect(() => {
      const v = this.visit();
      if (!this.form.controls.chiefComplaint.dirty) {
        this.form.controls.chiefComplaint.setValue(v.latest?.chiefComplaint ?? v.chiefComplaint ?? '');
        this.form.controls.priority.setValue(v.priority);
      }
    });
  }

  protected submit(): void {
    const v = this.form.getRawValue();
    const problems = this.problem(v);
    if (this.form.invalid || problems) {
      this.form.markAllAsTouched();
      this.error.set(problems ?? 'Some values are outside the possible range. Check the highlighted boxes.');
      return;
    }
    const body: AssessmentInput = { ...v, chiefComplaint: v.chiefComplaint.trim(), note: v.note.trim() || null };
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.clinical.assess(this.visit().id, body).subscribe({
      next: (visit) => {
        this.working.set(false);
        this.notice.set('Vitals saved.');
        this.form.markAsPristine();
        this.form.patchValue({
          temperatureC: null, pulseBpm: null, systolicMmhg: null, diastolicMmhg: null, respiratoryRate: null,
          oxygenPercent: null, weightKg: null, heightCm: null, painScore: null, note: '',
        });
        this.saved.emit(visit);
      },
      error: (e: unknown) => {
        this.working.set(false);
        this.error.set(describeError(e));
      },
    });
  }

  protected bp(a: Assessment): string {
    return a.systolicMmhg !== null && a.diastolicMmhg !== null ? `${a.systolicMmhg}/${a.diastolicMmhg}` : '—';
  }

  protected show(value: number | null, unit = ''): string {
    return value === null ? '—' : `${value}${unit}`;
  }

  private problem(v: ReturnType<typeof this.form.getRawValue>): string | null {
    const any = [v.temperatureC, v.pulseBpm, v.systolicMmhg, v.respiratoryRate, v.oxygenPercent, v.weightKg, v.heightCm, v.painScore]
      .some((x) => x !== null);
    if (!any) return 'Record at least one measurement.';
    if ((v.systolicMmhg === null) !== (v.diastolicMmhg === null)) return 'Blood pressure needs both numbers.';
    if (v.systolicMmhg !== null && v.diastolicMmhg !== null && v.systolicMmhg <= v.diastolicMmhg) {
      return 'The top blood pressure number must be higher than the bottom number.';
    }
    return null;
  }
}
