import { DatePipe, Location } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { describeError } from '../patients/patient.service';
import { METHOD_LABELS, Receipt, ugx } from './billing.models';
import { BillingService } from './billing.service';

/** A payment receipt, laid out to print. Opening it again later shows the same figures. */
@Component({
  selector: 'app-receipt-page',
  imports: [Loading, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './receipt-page.html',
  styleUrls: ['../patients/patients.scss', './document.scss'],
})
export class ReceiptPage {
  private readonly billing = inject(BillingService);
  private readonly location = inject(Location);

  /** The payment's entry id from the route. */
  readonly id = input.required<string>();

  protected readonly receipt = signal<Receipt | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;
  protected readonly method = (m: Receipt['method']) => METHOD_LABELS[m];

  constructor() {
    effect(() => {
      this.billing.receipt(this.id()).subscribe({
        next: (r) => this.receipt.set(r),
        error: (e: unknown) => this.error.set(describeError(e, 'Could not load this receipt.')),
      });
    });
  }

  protected print(): void {
    window.print();
  }

  protected back(): void {
    this.location.back();
  }
}
