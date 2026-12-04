import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { PillTone, StatusPill } from '../../shared/ui/status-pill';
import { ConsentGivenBy, ConsentStatusEntry, ConsentSummary, ConsentType } from './patient.models';
import { PatientService, describeError } from './patient.service';

type Decision = 'GRANT' | 'WITHDRAW' | 'DECLINE';

const TITLES: Record<ConsentType, string> = {
  DATA_PROCESSING: 'Use of personal data',
  CROSS_BORDER_STORAGE: 'Storage outside Uganda',
};
const TONES: Record<ConsentStatusEntry['status'], PillTone> = {
  GRANTED: 'green', WITHDRAWN: 'orange', DECLINED: 'orange', NOT_RECORDED: 'gray',
};

/** Shows where each consent stands and, for staff allowed to, records a new decision. History is never edited. */
@Component({
  selector: 'app-patient-consent',
  imports: [ReactiveFormsModule, StatusPill, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-consent.html',
  styleUrls: ['./patients.scss', './patient-consent.scss'],
})
export class PatientConsent implements OnInit {
  private readonly patients = inject(PatientService);

  readonly patientId = input.required<string>();
  readonly canWrite = input(false);
  /** Under-18 patients need someone else to consent: the form then hides "the patient" as an option. */
  readonly isMinor = input(false);

  protected readonly summary = signal<ConsentSummary | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly form = inject(FormBuilder).nonNullable.group({
    consentType: ['DATA_PROCESSING' as ConsentType],
    decision: ['GRANT' as Decision],
    givenBy: ['PATIENT' as ConsentGivenBy],
    note: [''],
  });

  ngOnInit(): void {
    this.reload();
  }

  protected title(t: ConsentType): string {
    return TITLES[t];
  }

  protected tone(s: ConsentStatusEntry['status']): PillTone {
    return TONES[s];
  }

  protected label(s: string): string {
    return s.charAt(0) + s.slice(1).toLowerCase().replaceAll('_', ' ');
  }

  protected needsNote(): boolean {
    return this.effectiveGivenBy() !== 'PATIENT';
  }

  protected effectiveGivenBy(): ConsentGivenBy {
    const chosen = this.form.controls.givenBy.value;
    return this.isMinor() && chosen === 'PATIENT' ? 'GUARDIAN' : chosen;
  }

  protected save(): void {
    if (this.busy()) {
      return;
    }
    const v = this.form.getRawValue();
    const note = v.note.trim();
    if (this.needsNote() && !note) {
      this.error.set('Say who gave the consent for the patient (name and relationship).');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.patients
      .recordConsent(this.patientId(), {
        consentType: v.consentType,
        granted: v.decision === 'GRANT',
        givenBy: this.effectiveGivenBy(),
        note: note || null,
      })
      .subscribe({
        next: (s) => {
          this.summary.set(s);
          this.form.patchValue({ note: '' });
          this.busy.set(false);
        },
        error: (e: unknown) => {
          this.busy.set(false);
          this.error.set(describeError(e));
        },
      });
  }

  private reload(): void {
    this.patients.consents(this.patientId()).subscribe({
      next: (s) => this.summary.set(s),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not load consent.')),
    });
  }
}
