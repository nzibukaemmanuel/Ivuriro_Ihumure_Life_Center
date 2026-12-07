import { DatePipe, Location } from '@angular/common';
import { Loading } from '../../shared/ui/loading';
import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { describeError } from '../patients/patient.service';
import { CreditNote, ugx } from './billing.models';
import { BillingService } from './billing.service';

/** A credit note for a reversed charge, laid out to print. Opening it again later shows the same figures. */
@Component({
  selector: 'app-credit-note-page',
  imports: [Loading, DatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './credit-note-page.html',
  styleUrls: ['../patients/patients.scss', './document.scss'],
})
export class CreditNotePage {
  private readonly billing = inject(BillingService);
  private readonly location = inject(Location);

  /** The reversal entry's id from the route. */
  readonly id = input.required<string>();

  protected readonly note = signal<CreditNote | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  constructor() {
    effect(() => {
      this.billing.creditNote(this.id()).subscribe({
        next: (n) => this.note.set(n),
        error: (e: unknown) => this.error.set(describeError(e, 'Could not load this credit note.')),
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
