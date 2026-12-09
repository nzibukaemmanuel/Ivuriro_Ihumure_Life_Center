import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime, distinctUntilChanged } from 'rxjs';
import { PatientSummary } from '../patients/patient.models';
import { PatientService, describeError } from '../patients/patient.service';

const MIN_CHARS = 2;
const MAX_RESULTS = 8;

/**
 * Finds an active patient by name, number, phone or National ID and reports the choice. Searching patients is
 * audited by the server like any other search, so it waits for a short pause in typing and for at least two letters.
 */
@Component({
  selector: 'app-patient-picker',
  imports: [ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="field">
      <label for="patient-q">Patient</label>
      <input id="patient-q" type="search" [formControl]="search" autocomplete="off"
             placeholder="Search by name, patient number, phone or National ID" />
    </div>
    @if (error(); as message) {
      <p class="err" role="alert">{{ message }}</p>
    }
    @if (results(); as list) {
      @if (list.length === 0) {
        <p class="hint">No active patient matches. Register the patient first.</p>
      } @else {
        <ul class="results" aria-label="Matching patients">
          @for (p of list; track p.id) {
            <li>
              <button type="button" (click)="picked.emit(p)">
                <strong>{{ p.firstName }} {{ p.lastName }}</strong>
                <small>{{ p.patientNumber }} · {{ p.ageYears }} yrs · {{ p.phone ?? 'no phone' }}</small>
              </button>
            </li>
          }
        </ul>
      }
    }
  `,
  styles: `
    :host { display: block; }
    .field { display: grid; gap: 4px; }
    label { font-size: 12px; font-weight: 600; color: var(--c-text-2); }
    input { height: 38px; padding: 0 10px; border: 1px solid var(--c-border-strong); border-radius: 8px; font-size: 13px; }
    input:focus-visible { outline: 2px solid var(--c-primary); outline-offset: 1px; }
    .err { color: var(--c-red); font-size: 12px; margin: 6px 0 0; }
    .hint { color: var(--c-text-2); font-size: 12px; margin: 6px 0 0; }
    .results { list-style: none; margin: 8px 0 0; padding: 0; border: 1px solid var(--c-border); border-radius: 8px; overflow: hidden; }
    .results li + li { border-top: 1px solid var(--c-border); }
    .results button {
      display: grid; width: 100%; text-align: left; gap: 2px; padding: 9px 12px; border: 0; background: var(--c-surface); color: var(--c-text);
      font: inherit; font-size: 13px; cursor: pointer;
    }
    .results button:hover { background: var(--c-hover); }
    .results button:focus-visible { outline: 2px solid var(--c-primary); outline-offset: -2px; }
    small { color: var(--c-text-2); font-size: 12px; }
  `,
})
export class PatientPicker {
  private readonly patients = inject(PatientService);

  readonly picked = output<PatientSummary>();

  protected readonly search = new FormControl('', { nonNullable: true });
  protected readonly results = signal<PatientSummary[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.search.valueChanges
      .pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((text) => this.find(text.trim()));
  }

  private find(text: string): void {
    this.error.set(null);
    if (text.length < MIN_CHARS) {
      this.results.set(null);
      return;
    }
    this.patients.search({ search: text, status: 'ACTIVE', page: 0, size: MAX_RESULTS }, true).subscribe({
      next: (page) => this.results.set(page.content),
      error: (e: unknown) => this.error.set(describeError(e, 'Could not search patients.')),
    });
  }
}
