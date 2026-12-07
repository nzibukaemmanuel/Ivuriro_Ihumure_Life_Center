import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { debounceTime, distinctUntilChanged, switchMap } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { describeError } from '../patients/patient.service';
import { Consultation, Diagnosis, Visit } from './clinical.models';
import { ClinicalService } from './clinical.service';

/**
 * The doctor's note. The visit's own doctor starts it, saves it as a draft as often as needed and completes it;
 * after that it is read-only and changes are dated addenda. Everyone else who can see the visit gets a read-only view.
 */
@Component({
  selector: 'app-consultation-panel',
  imports: [Loading, ReactiveFormsModule, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './consultation-panel.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './clinical.scss'],
})
export class ConsultationPanel {
  private readonly clinical = inject(ClinicalService);
  private readonly auth = inject(AuthService);

  readonly visit = input.required<Visit>();
  /** Sent after the note's state changes, so the page can refresh the visit's status. */
  readonly changed = output<void>();

  protected readonly note = signal<Consultation | null>(null);
  protected readonly loading = signal(true);
  protected readonly working = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly confirming = signal(false);
  protected readonly hits = signal<Diagnosis[]>([]);

  protected readonly mine = computed(
    () => this.auth.hasPermission('CONSULT_WRITE') && this.auth.user()?.id === this.visit().provider.id,
  );
  protected readonly editing = computed(() => this.mine() && this.note()?.status === 'DRAFT');
  protected readonly canStart = computed(() => this.mine() && !this.note() && this.visit().status === 'READY_FOR_DOCTOR');
  protected readonly canAddend = computed(() => this.mine() && this.note()?.status === 'COMPLETED');

  protected readonly form = new FormGroup({
    history: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4000)] }),
    examination: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4000)] }),
    plan: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(4000)] }),
    diagnoses: new FormArray<FormGroup<DiagnosisControls>>([]),
  });
  /** What the doctor charges this patient, typed when completing the note. Empty means use the price list. */
  protected readonly fee = new FormControl('', { nonNullable: true, validators: [Validators.pattern(/^\d{0,9}$/)] });
  protected readonly codeSearch = new FormControl('', { nonNullable: true });
  protected readonly addendum = new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.maxLength(2000)] });

  private loadedFor: string | null = null;

  constructor() {
    effect(() => {
      const id = this.visit().id;
      if (this.loadedFor !== id) {
        this.loadedFor = id;
        this.load(id);
      }
    });
    this.codeSearch.valueChanges
      .pipe(
        debounceTime(250),
        distinctUntilChanged(),
        switchMap((q) => this.clinical.searchCodes(q.trim())),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe({ next: (r) => this.hits.set(r), error: () => this.hits.set([]) });
  }

  private load(visitId: string): void {
    this.loading.set(true);
    this.clinical.consultation(visitId).subscribe({
      next: (c) => this.show(c),
      error: (e: unknown) => {
        this.loading.set(false);
        if (!(e instanceof HttpErrorResponse && e.status === 404)) {
          this.error.set(describeError(e, 'Could not load the consultation note.'));
        }
      },
    });
  }

  private show(c: Consultation): void {
    this.note.set(c);
    this.loading.set(false);
    this.form.controls.history.setValue(c.history ?? '');
    this.form.controls.examination.setValue(c.examination ?? '');
    this.form.controls.plan.setValue(c.plan ?? '');
    this.form.controls.diagnoses.clear();
    c.diagnoses.forEach((d) => this.addDiagnosis(d));
    this.form.markAsPristine();
  }

  protected start(): void {
    this.run(this.clinical.startConsultation(this.visit().id), 'Consultation started.');
  }

  protected save(): void {
    const c = this.note();
    if (!c || !this.valid()) return;
    this.run(this.clinical.saveConsultation(this.visit().id, this.draft(c)), 'Draft saved.');
  }

  protected askComplete(): void {
    if (this.valid()) this.confirming.set(true);
  }

  protected complete(): void {
    const c = this.note();
    if (!c || this.fee.invalid) return;
    const typed = this.fee.value.trim();
    const feeUgx = typed === '' ? undefined : Number(typed);
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.confirming.set(false);
    // Save what is on the screen first, so nothing typed is lost, then lock the note.
    this.clinical.saveConsultation(this.visit().id, this.draft(c)).pipe(
      switchMap((saved) => this.clinical.completeConsultation(this.visit().id, saved.version, feeUgx)),
    ).subscribe({
      next: (done) => this.finished(done, 'The note is complete. It can no longer be edited; add an addendum if something changes.'),
      error: (e: unknown) => this.failed(e),
    });
  }

  protected addAddendum(): void {
    if (this.addendum.invalid) {
      this.addendum.markAsTouched();
      return;
    }
    this.run(this.clinical.addAddendum(this.visit().id, this.addendum.value.trim()), 'Addendum added.', () => this.addendum.reset(''));
  }

  protected addDiagnosis(d: Diagnosis = { icd10Code: null, description: '', primary: false }): void {
    this.form.controls.diagnoses.push(
      new FormGroup<DiagnosisControls>({
        icd10Code: new FormControl(d.icd10Code ?? '', { nonNullable: true, validators: [Validators.pattern(/^([A-Za-z][0-9]{2}(\.[0-9A-Za-z]{1,4})?)?$/)] }),
        description: new FormControl(d.description, { nonNullable: true, validators: [Validators.required, Validators.maxLength(200)] }),
        primary: new FormControl(d.primary, { nonNullable: true }),
      }),
    );
  }

  protected pick(hit: Diagnosis): void {
    this.addDiagnosis({ ...hit, primary: this.form.controls.diagnoses.length === 0 });
    this.codeSearch.reset('');
    this.hits.set([]);
    this.form.markAsDirty();
  }

  protected remove(i: number): void {
    this.form.controls.diagnoses.removeAt(i);
    this.form.markAsDirty();
  }

  protected makeMain(i: number): void {
    this.form.controls.diagnoses.controls.forEach((g, n) => g.controls.primary.setValue(n === i));
    this.form.markAsDirty();
  }

  private valid(): boolean {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set('Some entries need attention: every diagnosis needs a name, and codes look like B50.9.');
      return false;
    }
    return true;
  }

  private draft(c: Consultation) {
    const v = this.form.getRawValue();
    return {
      version: c.version,
      history: v.history,
      examination: v.examination,
      plan: v.plan,
      diagnoses: v.diagnoses.map((d) => ({ icd10Code: d.icd10Code.trim().toUpperCase() || null, description: d.description.trim(), primary: d.primary })),
    };
  }

  private run(call: ReturnType<ClinicalService['startConsultation']>, success: string, after?: () => void): void {
    this.working.set(true);
    this.error.set(null);
    this.notice.set(null);
    call.subscribe({
      next: (c) => {
        after?.();
        this.finished(c, success);
      },
      error: (e: unknown) => this.failed(e),
    });
  }

  private finished(c: Consultation, message: string): void {
    this.working.set(false);
    this.show(c);
    this.notice.set(message);
    this.changed.emit();
  }

  private failed(e: unknown): void {
    this.working.set(false);
    if (e instanceof HttpErrorResponse && e.status === 409 && (e.error as { code?: string } | null)?.code === 'CONCURRENT_UPDATE') {
      this.error.set('Someone else changed this note. It has been reloaded; check it and try again.');
      this.load(this.visit().id);
      return;
    }
    this.error.set(describeError(e));
  }
}

interface DiagnosisControls {
  icd10Code: FormControl<string>;
  description: FormControl<string>;
  primary: FormControl<boolean>;
}
