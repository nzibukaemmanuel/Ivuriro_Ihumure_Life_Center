import { DatePipe, Location } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { ExportMenu } from '../../shared/ui/export-menu';
import { describeError } from '../patients/patient.service';
import { Statement, ugx } from './billing.models';
import { BillingService } from './billing.service';

/** A patient's statement: every charge and payment in order with the balance after each, laid out to print. */
@Component({
  selector: 'app-statement-page',
  imports: [Loading, DatePipe, ExportMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './statement-page.html',
  styleUrls: ['../patients/patients.scss', './document.scss'],
})
export class StatementPage {
  private readonly billing = inject(BillingService);
  private readonly location = inject(Location);

  /** The patient's id from the route. */
  readonly patientId = input.required<string>();

  protected readonly statement = signal<Statement | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  constructor() {
    effect(() => {
      this.billing.statement(this.patientId()).subscribe({
        next: (s) => this.statement.set(s),
        error: (e: unknown) => this.error.set(describeError(e, 'Could not load this statement.')),
      });
    });
  }

  protected print(): void {
    window.print();
  }

  protected back(): void {
    this.location.back();
  }

  protected exportRows(format: ExportFormat): void {
    const s = this.statement();
    if (!s) return;
    void downloadTable(format, exportName('statement-' + s.patient.patientNumber),
      ['Date', 'Type', 'Details', 'Number', 'Charged (UGX)', 'Paid / credited (UGX)', 'Balance (UGX)'],
      s.lines.map((l) => [stamp(l.at), l.kind, l.description, l.number, l.chargeUgx || null, l.creditUgx || null, l.balanceUgx]),
      'patient-statement');
  }
}
