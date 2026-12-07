import { HttpErrorResponse } from '@angular/common/http';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { DuplicateCandidate, Patient, PatientInput } from './patient.models';
import { PatientService, describeError } from './patient.service';

const TEXT_FIELDS = [
  'otherNames', 'phone', 'alternativePhone', 'email', 'nationalId', 'district', 'address',
  'nextOfKinName', 'nextOfKinRelationship', 'nextOfKinPhone', 'bloodGroup',
] as const;

/** Registers a new patient, or edits one when the route carries an id. */
@Component({
  selector: 'app-patient-form',
  imports: [Loading, ReactiveFormsModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-form.html',
  styleUrls: ['./patients.scss', './patient-form.scss'],
})
export class PatientForm implements OnInit {
  private readonly patients = inject(PatientService);
  private readonly router = inject(Router);

  /** Bound from the route (`:id`); absent when registering. */
  readonly id = input<string>();

  protected readonly today = new Date().toISOString().slice(0, 10);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    firstName: ['', [Validators.required, Validators.maxLength(80)]],
    lastName: ['', [Validators.required, Validators.maxLength(80)]],
    otherNames: [''],
    sex: ['FEMALE' as PatientInput['sex'], Validators.required],
    dateOfBirth: ['', Validators.required],
    dobEstimated: [false],
    phone: [''],
    alternativePhone: [''],
    email: ['', Validators.email],
    nationalId: [''],
    district: [''],
    address: [''],
    nextOfKinName: [''],
    nextOfKinRelationship: [''],
    nextOfKinPhone: [''],
    bloodGroup: [''],
  });

  protected readonly busy = signal(false);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly duplicates = signal<DuplicateCandidate[]>([]);
  private version = 0;

  constructor() {
    // Changing anything invalidates a duplicate warning: the matches were for the old values.
    this.form.valueChanges.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(() => this.duplicates.set([]));
  }

  ngOnInit(): void {
    const id = this.id();
    if (id) {
      this.loading.set(true);
      this.patients.get(id).subscribe({
        next: (p) => {
          this.fill(p);
          this.loading.set(false);
        },
        error: (e: unknown) => {
          this.loading.set(false);
          this.error.set(describeError(e, 'Could not load the patient.'));
        },
      });
    }
  }

  protected get editing(): boolean {
    return !!this.id();
  }

  protected submit(confirmNotDuplicate = false): void {
    if (this.busy()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const input = this.toInput();
    const id = this.id();
    const request = id
      ? this.patients.update(id, this.version, input)
      : this.patients.register(input, confirmNotDuplicate);
    request.subscribe({
      next: (p) => void this.router.navigate(['/patients', p.id]),
      error: (e: unknown) => this.fail(e),
    });
  }

  protected confirmDifferentPerson(): void {
    this.submit(true);
  }

  /** The message to show under a field: the server's finding wins over a generic one. */
  protected problem(name: string, generic: string): string | null {
    const c = this.form.get(name);
    if (!c) return null;
    if (!c.touched && !c.errors?.['server']) return null;
    if (c.errors?.['server']) return c.errors['server'] as string;
    return c.invalid ? generic : null;
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    const body = e instanceof HttpErrorResponse ? e.error : null;
    if (e instanceof HttpErrorResponse && e.status === 409 && body?.code === 'POSSIBLE_DUPLICATE') {
      this.duplicates.set(body.details as DuplicateCandidate[]);
      return;
    }
    if (e instanceof HttpErrorResponse && body?.violations?.length) {
      for (const v of body.violations as { field: string; message: string }[]) {
        const control = this.form.get(v.field);
        if (control) {
          control.setErrors({ server: v.message });
          control.markAsTouched();
        }
      }
      this.error.set('Please correct the highlighted fields.');
      return;
    }
    this.error.set(describeError(e, 'Could not save the patient.'));
  }

  private toInput(): PatientInput {
    const v = this.form.getRawValue();
    const blank = (s: string) => (s.trim() === '' ? null : s.trim());
    const optional = Object.fromEntries(TEXT_FIELDS.map((f) => [f, blank(v[f])]));
    return {
      firstName: v.firstName.trim(),
      lastName: v.lastName.trim(),
      sex: v.sex,
      dateOfBirth: v.dateOfBirth,
      dobEstimated: v.dobEstimated,
      ...optional,
    } as PatientInput;
  }

  private fill(p: Patient): void {
    this.version = p.version;
    this.form.reset(
      {
        firstName: p.firstName,
        lastName: p.lastName,
        otherNames: p.otherNames ?? '',
        sex: p.sex,
        dateOfBirth: p.dateOfBirth,
        dobEstimated: p.dobEstimated,
        phone: p.phone ?? '',
        alternativePhone: p.alternativePhone ?? '',
        email: p.email ?? '',
        nationalId: p.nationalId ?? '',
        district: p.district ?? '',
        address: p.address ?? '',
        nextOfKinName: p.nextOfKinName ?? '',
        nextOfKinRelationship: p.nextOfKinRelationship ?? '',
        nextOfKinPhone: p.nextOfKinPhone ?? '',
        bloodGroup: p.bloodGroup ?? '',
      },
      { emitEvent: false },
    );
  }
}
