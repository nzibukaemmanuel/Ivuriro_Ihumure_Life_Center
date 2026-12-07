import { DatePipe, Location } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { describeError } from '../patients/patient.service';
import { Invoice, ugx } from './billing.models';
import { BillingService } from './billing.service';

/** A visit's invoice, laid out to print. Lines struck off after issue are shown crossed out. */
@Component({
  selector: 'app-invoice-page',
  imports: [Loading, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './invoice-page.html',
  styleUrls: ['../patients/patients.scss', './document.scss'],
})
export class InvoicePage {
  private readonly billing = inject(BillingService);
  private readonly location = inject(Location);

  /** The visit id from the route. */
  readonly visitId = input.required<string>();

  protected readonly invoice = signal<Invoice | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  constructor() {
    effect(() => {
      this.billing.invoice(this.visitId()).subscribe({
        next: (i) => this.invoice.set(i),
        error: (e: unknown) => this.error.set(describeError(e, 'Could not load this invoice.')),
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
