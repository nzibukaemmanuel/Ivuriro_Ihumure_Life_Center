import { HttpClient, HttpParams } from '@angular/common/http';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { ExportMenu } from '../../shared/ui/export-menu';
import { ugx } from '../billing/billing.models';
import { describeError } from '../patients/patient.service';
import { Report } from './reports.models';

function isoDay(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** Counts and money totals for a date range. Numbers only: nothing here identifies a patient. */
@Component({
  selector: 'app-reports-page',
  imports: [Loading, ReactiveFormsModule, ExportMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './reports-page.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', '../billing/billing.scss', './reports.scss'],
})
export class ReportsPage {
  private readonly http = inject(HttpClient);

  protected readonly report = signal<Report | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  protected readonly range = new FormGroup({
    from: new FormControl(isoDay(new Date(new Date().getFullYear(), new Date().getMonth(), 1)), { nonNullable: true, validators: [Validators.required] }),
    to: new FormControl(isoDay(new Date()), { nonNullable: true, validators: [Validators.required] }),
  });

  constructor() {
    this.load();
  }

  protected load(): void {
    const { from, to } = this.range.getRawValue();
    if (this.range.invalid) {
      this.range.markAllAsTouched();
      return;
    }
    if (to < from) {
      this.error.set('The end date cannot be before the start date.');
      return;
    }
    this.loading.set(true);
    this.error.set(null);
    this.http.get<Report>('/api/v1/reports/summary', { params: new HttpParams().set('from', from).set('to', to) }).subscribe({
      next: (r) => {
        this.report.set(r);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the report.'));
      },
    });
  }

  protected print(): void {
    window.print();
  }

  /** Saves every figure in the report as Excel, PDF or CSV: one row per figure. */
  protected exportRows(format: ExportFormat): void {
    const r = this.report();
    if (!r) return;
    const rows: (string | number)[][] = [];
    for (const [section, figures] of Object.entries(r)) {
      if (typeof figures === 'object' && figures !== null && !Array.isArray(figures)) {
        for (const [name, value] of Object.entries(figures as Record<string, number>)) rows.push([section, name, value]);
      }
    }
    for (const d of r.doctors) {
      rows.push([`doctor: ${d.name}`, 'patients seen', d.patientsSeen], [`doctor: ${d.name}`, 'consultations completed', d.consultationsCompleted],
        [`doctor: ${d.name}`, 'lab tests ordered', d.labTestsOrdered], [`doctor: ${d.name}`, 'prescriptions written', d.prescriptionsWritten]);
    }
    void downloadTable(format, exportName(`report-${r.from}-to-${r.to}`), ['Section', 'Figure', 'Value'], rows);
  }
}
