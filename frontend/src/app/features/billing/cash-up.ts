import { DatePipe } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { ExportMenu } from '../../shared/ui/export-menu';
import { describeError } from '../patients/patient.service';
import { CashUp, METHOD_LABELS, ugx } from './billing.models';
import { BillingService } from './billing.service';

function today(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** End of day: what was taken, by cash, mobile money and bank, and by whom, so the till can be matched to the books. */
@Component({
  selector: 'app-cash-up',
  imports: [Loading, RouterLink, DatePipe, ExportMenu],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cash-up.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class CashUpPage {
  private readonly billing = inject(BillingService);

  protected readonly day = signal(today());
  protected readonly result = signal<CashUp | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;
  protected readonly method = (m: string) => METHOD_LABELS[m as keyof typeof METHOD_LABELS] ?? m;
  protected readonly isEmpty = computed(() => (this.result()?.payments.length ?? 0) === 0);

  constructor() {
    this.load();
  }

  protected setDay(value: string): void {
    if (!value) return;
    this.day.set(value);
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.billing.cashUp(this.day()).subscribe({
      next: (r) => {
        this.result.set(r);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the cash-up.'));
      },
    });
  }

  protected print(): void {
    window.print();
  }

  protected exportRows(format: ExportFormat): void {
    const r = this.result();
    if (!r) return;
    void downloadTable(format, exportName('cash-up-' + r.date),
      ['Receipt', 'Time', 'Patient number', 'Patient', 'Paid by', 'Reference', 'Amount (UGX)', 'Received by', 'Reversed'],
      r.payments.map((p) => [p.receiptNumber, stamp(p.paidAt), p.patientNumber, p.patientName, this.method(p.method), p.reference, p.amountUgx, p.receivedBy, p.reversed ? 'Yes' : '']),
      'cash-up');
  }
}
