import { PAGE_SIZE } from '../../core/paging';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { PatientPicker } from '../appointments/patient-picker';
import { PatientSummary } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { Debtors, ugx } from './billing.models';
import { BillingService } from './billing.service';


/** Who owes the clinic money, largest debt first, plus a way to open any patient's account. */
@Component({
  selector: 'app-debtors',
  imports: [RouterLink, DatePipe, PatientPicker],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './debtors.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class DebtorsPage {
  private readonly billing = inject(BillingService);
  private readonly router = inject(Router);

  protected readonly page = signal(0);
  protected readonly result = signal<Debtors | null>(null);
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.billing.debtors(this.page(), PAGE_SIZE).subscribe({
      next: (r) => {
        this.result.set(r);
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.loading.set(false);
        this.error.set(describeError(e, 'Could not load the list of patients who owe.'));
      },
    });
  }

  protected go(delta: number): void {
    this.page.update((p) => p + delta);
    this.load();
  }

  protected open(p: PatientSummary): void {
    void this.router.navigate(['/billing/patients', p.id]);
  }
}
