import { AuthService } from '../../core/auth/auth.service';
import { Loading } from '../../shared/ui/loading';
import { PAGE_SIZE } from '../../core/paging';
import { PageSizeSelect } from '../../shared/ui/page-size';
import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ExportFormat, downloadTable, exportName } from '../../shared/export';
import { stamp } from '../../shared/csv';
import { EMPTY_FILTER, ListFilter, ListFilterValue, filterRows } from '../../shared/ui/list-filter';
import { RowMenu, RowMenuItem } from '../../shared/ui/row-menu';
import { PatientPicker } from '../appointments/patient-picker';
import { PatientSummary } from '../patients/patient.models';
import { describeError } from '../patients/patient.service';
import { Debtor, Debtors, ugx } from './billing.models';
import { BillingService } from './billing.service';


/** Who owes the clinic money, largest debt first, plus a way to open any patient's account. */
@Component({
  selector: 'app-debtors',
  imports: [Loading, RouterLink, DatePipe, PatientPicker, RowMenu, ListFilter, PageSizeSelect],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './debtors.html',
  styleUrls: ['../patients/patients.scss', '../users/users.scss', './billing.scss'],
})
export class DebtorsPage {
  private readonly billing = inject(BillingService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  protected readonly page = signal(0);
  protected readonly size = signal(PAGE_SIZE);
  protected readonly result = signal<Debtors | null>(null);
  protected readonly filter = signal<ListFilterValue>(EMPTY_FILTER);
  protected readonly shown = computed(() =>
    filterRows(this.result()?.content ?? [], this.filter(), (d) => `${d.fullName} ${d.patientNumber}`, (d) => d.oldestChargeAt));
  protected readonly canSeePrices = computed(() => this.auth.hasPermission('PRICE_READ'));
  protected readonly loading = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly ugx = ugx;

  constructor() {
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.billing.debtors(this.page(), this.size()).subscribe({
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

protected setSize(n: number): void {
    this.size.set(n);
    this.page.set(0);
    this.load();
  }

  protected go(delta: number): void {
    this.page.update((p) => p + delta);
    this.load();
  }

  protected menu(d: Debtor): RowMenuItem[] {
    const items: RowMenuItem[] = [{ label: 'Open account', link: ['/billing/patients', d.patientId] }];
    if (this.auth.hasPermission('PATIENT_READ')) items.push({ label: 'Patient record', link: ['/patients', d.patientId] });
    return items;
  }

  protected open(p: PatientSummary): void {
    void this.router.navigate(['/billing/patients', p.id]);
  }
  /** Saves the rows now on screen (after any search or dates) as a spreadsheet. */
  protected exportRows(format: ExportFormat): void {
    void downloadTable(format, exportName('debtors'), ['Patient number', 'Patient', 'Charged (UGX)', 'Paid (UGX)', 'Owes (UGX)', 'Owing since', 'Last payment'],
      this.shown().map((d) => [d.patientNumber, d.fullName, d.chargedUgx, d.paidUgx, d.balanceUgx, stamp(d.oldestChargeAt), stamp(d.lastPaymentAt)]));
  }
}
